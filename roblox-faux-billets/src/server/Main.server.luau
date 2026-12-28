--!strict
-- Le serveur décide de tout : production, ventes, achats, police, sauvegarde.
local Players = game:GetService("Players")
local ReplicatedStorage = game:GetService("ReplicatedStorage")
local Config = require(ReplicatedStorage.Shared.Config)
local World = require(script.Parent.World)
local Data = require(script.Parent.Data)

local TICK = 0.1
local AUTOSAVE = 90

local remotes = Instance.new("Folder")
remotes.Name = "Remotes"
local function remote(name: string): RemoteEvent
	local r = Instance.new("RemoteEvent")
	r.Name = name
	r.Parent = remotes
	return r
end
local StateEvent = remote("State") -- serveur -> client : état complet
local NoticeEvent = remote("Notice") -- serveur -> client : messages et effets
local BuyEvent = remote("Buy") -- client -> serveur : acheter un équipement
local ReadyEvent = remote("Ready") -- client -> serveur : interface prête

type Session = {
	player: Player, plot: World.Plot,
	cash: number, stock: number, bag: number, heat: number, rebirths: number,
	levels: Config.Levels,
	printed: number, auto: number, lastHand: number, lastSave: number,
	raid: { left: number, car: Model, position: Vector3 }?,
	dirty: boolean, canSave: boolean, tutorial: number,
	cashStat: StringValue, rebirthStat: IntValue,
}

local plots, buyers, airport = World.build()
local sessions: { [Player]: Session } = {}
local taken: { [number]: Player } = {}
local closing = false
local pendingSaves = 0 -- le serveur attend qu'elles finissent avant de s'éteindre

local function notice(s: Session, kind: string, message: string, extra: any?)
	NoticeEvent:FireClient(s.player, kind, message, extra)
end

local function rootOf(player: Player): BasePart?
	local character = player.Character
	return character and character:FindFirstChild("HumanoidRootPart") :: BasePart?
end

local function near(player: Player, position: Vector3, distance: number): boolean
	local root = rootOf(player)
	return root ~= nil and (root.CFrame.Position - position).Magnitude <= distance
end

local function inside(s: Session): boolean
	local root = rootOf(s.player)
	if not root then
		return false
	end
	local p = s.plot.cf:PointToObjectSpace(root.CFrame.Position)
	return math.abs(p.X) < World.HALF_X and math.abs(p.Z) < World.HALF_Z
end

local function snapshot(s: Session)
	return {
		cash = s.cash, stock = s.stock, bag = s.bag, heat = s.heat, rebirths = s.rebirths,
		levels = s.levels, raid = if s.raid then s.raid.left else nil, saving = s.canSave,
		plot = s.plot.index, tutorial = s.tutorial,
	}
end

local function refreshPlot(s: Session)
	local realism = Config.realism(s.levels)
	local tier = Config.tier(realism)
	local m = s.plot.model
	m:SetAttribute("Tier", tier)
	m:SetAttribute("Interval", Config.interval(s.levels))
	s.plot.info.Text = `{Config.Tiers[tier].name} - réalisme {realism} %`
end

local function save(s: Session)
	if not s.canSave then
		return
	end
	s.lastSave = os.clock()
	pendingSaves += 1
	Data.save(s.player.UserId, {
		cash = s.cash, stock = s.stock, bag = s.bag, rebirths = s.rebirths,
		levels = table.clone(s.levels), tutorial = s.tutorial,
	})
	pendingSaves -= 1
end

local function buy(s: Session, id: string)
	local line = Config.LineById[id]
	if not line then
		return
	end
	local level = s.levels[id]
	local cost = Config.cost(id, level)
	if not cost then
		notice(s, "error", "Déjà au niveau maximum")
		return
	end
	if s.cash < cost then
		notice(s, "error", `Il te manque {Config.money(cost - s.cash)}`)
		return
	end
	local before = Config.tier(Config.realism(s.levels))
	s.cash -= cost
	s.levels[id] = level + 1
	s.tutorial = math.max(s.tutorial, 3)
	s.dirty = true
	World.setGear(s.plot, id, level + 1)
	refreshPlot(s)
	local after = Config.tier(Config.realism(s.levels))
	if after > before then
		notice(s, "tier", Config.Tiers[after].name, after)
	else
		notice(s, "buy", `{line.icon} {line.names[level + 2]} installé !`)
	end
end

local function endRaid(s: Session)
	if s.raid then
		s.raid.car:Destroy()
		s.raid = nil
	end
	s.heat = 0
	s.dirty = true
end

local function caught(s: Session)
	local fine = math.floor(s.cash * Config.RAID_FINE)
	s.cash -= fine
	s.bag = 0
	endRaid(s)
	notice(s, "caught", `Attrapé par la police ! Amende de {Config.money(fine)}`)
end

local function startRaid(s: Session)
	local root = rootOf(s.player)
	if s.raid or not root then
		return
	end
	-- la voiture arrive du côté opposé à l'entrepôt
	local away = (root.CFrame.Position - s.plot.cf.Position) * Vector3.new(1, 0, 1)
	local dir = if away.Magnitude > 1 then away.Unit else Vector3.new(0, 0, 1)
	local position = root.CFrame.Position * Vector3.new(1, 0, 1) + dir * 60
	local car = World.policeCar()
	car:PivotTo(CFrame.lookAt(position + Vector3.new(0, 2, 0), position + Vector3.new(0, 2, 0) - dir))
	car.Parent = workspace
	s.raid = { left = Config.RAID_TIME, car = car, position = position }
	s.dirty = true
	notice(s, "raid", "POLICE ! Rentre vite dans ton entrepôt !")
end

local function stepRaid(s: Session, dt: number)
	local raid = s.raid
	if not raid then
		return
	end
	local before = math.ceil(raid.left)
	raid.left -= dt
	if math.ceil(raid.left) ~= before then
		s.dirty = true
	end
	local root = rootOf(s.player)
	if inside(s) or raid.left <= 0 then
		endRaid(s)
		notice(s, "escaped", "Tu as semé la police !")
		return
	end
	if not root then
		return
	end
	local target = root.CFrame.Position * Vector3.new(1, 0, 1)
	local gap = target - raid.position
	if gap.Magnitude < 7 then
		caught(s)
		return
	end
	raid.position += gap.Unit * math.min(gap.Magnitude, Config.POLICE_SPEED * dt)
	local eye = raid.position + Vector3.new(0, 2, 0)
	raid.car:PivotTo(CFrame.lookAt(eye, eye + gap.Unit))
	local blink = math.floor(raid.left * 5) % 2 == 0
	for i = 1, 2 do
		local lamp = raid.car:FindFirstChild("Gyro" .. i)
		local light = lamp and lamp:FindFirstChildOfClass("PointLight")
		if light then
			light.Enabled = blink == (i == 1)
		end
	end
end

local function sell(s: Session, index: number)
	local buyer = Config.Buyers[index]
	if not near(s.player, buyers[index].position, 20) then
		return
	end
	if s.raid then
		notice(s, "error", "Pas maintenant, la police arrive !")
		return
	end
	if s.bag <= 0 then
		notice(s, "error", "Ton sac est vide. Ramasse des billets dans ta caisse.")
		return
	end
	local realism = Config.realism(s.levels)
	if realism < buyer.min then
		notice(s, "error", `« C'est quoi ce torchon ? » Il faut {buyer.min} % de réalisme.`)
		return
	end
	local count = s.bag
	local gain = math.floor(count * Config.billValue(s.levels, s.rebirths) * buyer.mult)
	s.bag = 0
	s.cash += gain
	s.heat = math.min(Config.HEAT_MAX, s.heat + Config.heatGain(buyer, s.levels, count))
	s.tutorial = math.max(s.tutorial, 2)
	s.dirty = true
	notice(s, "sell", `+{Config.money(gain)}`, count)
	if s.heat >= Config.HEAT_MAX then
		startRaid(s)
	end
end

local function rebirth(s: Session)
	if not near(s.player, airport.position, 20) then
		return
	end
	if s.raid then
		notice(s, "error", "Pas maintenant, la police arrive !")
		return
	end
	if Config.realism(s.levels) < 100 then
		notice(s, "error", `Il faut 100 % de réalisme (tu as {Config.realism(s.levels)} %).`)
		return
	end
	s.rebirths += 1
	s.cash, s.stock, s.bag, s.heat = 0, 0, 0, 0
	s.printed, s.auto = 0, 0
	s.levels = Config.newLevels()
	for id, level in pairs(s.levels) do
		World.setGear(s.plot, id, level)
	end
	refreshPlot(s)
	s.dirty = true
	notice(s, "rebirth", `Nouvelle identité ! Gains x{1 + s.rebirths} pour toujours`)
	task.spawn(save, s)
end

local function step(s: Session, dt: number)
	local capacity = Config.capacity(s.levels)
	local before = s.stock
	if s.stock < capacity then
		s.printed += dt / Config.interval(s.levels)
		local whole = math.floor(s.printed)
		s.printed -= whole
		s.stock = math.min(capacity, s.stock + whole)
	end
	-- livreur : vend une partie du stock au prix normal, sans attirer la police
	if s.levels.livreur > 0 then
		s.auto = math.min(s.auto + dt * Config.deliveryRate(s.levels), 5)
		local count = math.min(math.floor(s.auto), s.stock)
		if count > 0 then
			s.auto -= count
			s.stock -= count
			s.cash += count * Config.billValue(s.levels, s.rebirths)
			s.dirty = true
		end
	end
	-- ramassage : il suffit de marcher près de la caisse
	if s.stock > 0 and s.bag < capacity and near(s.player, (s.plot.cf * World.CRATE).Position, 8) then
		local count = math.min(s.stock, capacity - s.bag)
		s.stock -= count
		s.bag += count
		s.tutorial = math.max(s.tutorial, 1)
		s.dirty = true
		if count >= 3 then
			notice(s, "pickup", `+{count} billets`)
		end
	end
	if s.stock ~= before then
		s.dirty = true
	end
	if s.raid then
		stepRaid(s, dt)
	elseif s.heat > 0 then
		local old = math.floor(s.heat)
		s.heat = math.max(0, s.heat - Config.HEAT_DECAY * dt)
		if math.floor(s.heat) ~= old then
			s.dirty = true
		end
	end
end

local function flush(s: Session)
	if not s.dirty then
		return
	end
	s.dirty = false
	local capacity = Config.capacity(s.levels)
	World.setStock(s.plot, s.stock, capacity)
	s.plot.model:SetAttribute("Running", s.stock < capacity)
	s.cashStat.Value = Config.money(s.cash)
	s.rebirthStat.Value = s.rebirths
	StateEvent:FireClient(s.player, snapshot(s))
end

local function claimPlot(player: Player): World.Plot?
	for _, plot in ipairs(plots) do
		if not taken[plot.index] then
			taken[plot.index] = player
			return plot
		end
	end
	return nil
end

local function releasePlot(plot: World.Plot)
	taken[plot.index] = nil
	plot.model:SetAttribute("Owner", 0)
	plot.model:SetAttribute("Running", false)
	plot.model:SetAttribute("Tier", 1)
	plot.sign.Text = "ENTREPÔT LIBRE"
	plot.info.Text = ""
	plot.handPrompt.Enabled = false
	World.setStock(plot, 0, Config.Capacity[1])
	for _, line in ipairs(Config.Lines) do
		World.setGear(plot, line.id, 0)
	end
end

local function number(value: any, max: number): number
	if type(value) ~= "number" or value ~= value then
		return 0
	end
	return math.clamp(math.floor(value), 0, max)
end

local function onCharacter(player: Player, character: Model)
	local s = sessions[player]
	if not s then
		return
	end
	local humanoid = character:WaitForChild("Humanoid", 10) :: Humanoid?
	local root = character:WaitForChild("HumanoidRootPart", 10)
	if not humanoid or not root then
		return
	end
	humanoid.WalkSpeed = Config.WALK_SPEED
	humanoid.Died:Connect(function()
		if sessions[player] == s and s.raid then
			caught(s)
		end
	end)
	task.wait(0.15) -- laisse Roblox finir de placer le personnage
	if character.Parent and sessions[player] == s then
		-- à l'entrée, tourné vers la presse
		character:PivotTo(s.plot.cf * CFrame.new(0, 4, -19) * CFrame.Angles(0, math.pi, 0))
	end
end

local function onPlayer(player: Player)
	if sessions[player] then
		return
	end
	local plot = claimPlot(player)
	if not plot then
		player:Kick("Serveur complet, réessaie dans un instant.")
		return
	end
	local ok, saved = Data.load(player.UserId)
	if not player.Parent then -- parti pendant le chargement
		releasePlot(plot)
		return
	end
	local stats = Instance.new("Folder")
	stats.Name = "leaderstats"
	local cashStat = Instance.new("StringValue")
	cashStat.Name = "Argent"
	cashStat.Parent = stats
	local rebirthStat = Instance.new("IntValue")
	rebirthStat.Name = "Identités"
	rebirthStat.Parent = stats
	stats.Parent = player

	local d = if type(saved) == "table" then saved else {}
	local levels = Config.newLevels()
	if type(d.levels) == "table" then
		for id in pairs(levels) do
			levels[id] = number(d.levels[id], Config.MAX_LEVEL)
		end
	end
	local capacity = Config.capacity(levels)
	local s: Session = {
		player = player, plot = plot,
		cash = number(d.cash, 1e300), stock = number(d.stock, capacity), bag = number(d.bag, capacity),
		heat = 0, rebirths = number(d.rebirths, 1e6), levels = levels,
		printed = 0, auto = 0, lastHand = 0, lastSave = os.clock(), raid = nil,
		dirty = true, canSave = ok, tutorial = number(d.tutorial, 3),
		cashStat = cashStat, rebirthStat = rebirthStat,
	}
	plot.model:SetAttribute("Owner", player.UserId)
	plot.sign.Text = "ENTREPÔT DE " .. player.DisplayName
	plot.handPrompt.Enabled = true
	for id, level in pairs(levels) do
		World.setGear(plot, id, level)
	end
	refreshPlot(s)
	sessions[player] = s
	player.CharacterAdded:Connect(function(character)
		onCharacter(player, character)
	end)
	if player.Character then
		task.spawn(onCharacter, player, player.Character)
	end
end

local function onLeave(player: Player)
	local s = sessions[player]
	if not s then
		return
	end
	sessions[player] = nil
	if s.raid then -- quitter pendant une descente ne sauve pas le sac
		s.cash -= math.floor(s.cash * Config.RAID_FINE)
		s.bag = 0
		s.raid.car:Destroy()
		s.raid = nil
	end
	releasePlot(s.plot)
	if not closing then
		save(s)
	end
end

for _, plot in ipairs(plots) do
	local function owner(player: Player): Session?
		local s = sessions[player]
		return if s and s.plot == plot then s else nil
	end
	for id, station in pairs(plot.stations) do
		station.prompt.Triggered:Connect(function(player)
			local s = owner(player)
			if s then
				buy(s, id)
			end
		end)
	end
	plot.handPrompt.Triggered:Connect(function(player)
		local s = owner(player)
		if not s or os.clock() - s.lastHand < Config.HAND_COOLDOWN then
			return
		end
		s.lastHand = os.clock()
		if s.bag >= Config.capacity(s.levels) then
			notice(s, "error", "Ton sac est plein !")
			return
		end
		s.bag += 1
		s.tutorial = math.max(s.tutorial, 1)
		s.dirty = true
		notice(s, "pickup", "+1 billet")
	end)
end
for i, buyer in ipairs(buyers) do
	buyer.prompt.Triggered:Connect(function(player)
		local s = sessions[player]
		if s then
			sell(s, i)
		end
	end)
end
airport.prompt.Triggered:Connect(function(player)
	local s = sessions[player]
	if s then
		rebirth(s)
	end
end)
BuyEvent.OnServerEvent:Connect(function(player, id)
	local s = sessions[player]
	if s and type(id) == "string" then
		buy(s, id)
	end
end)
ReadyEvent.OnServerEvent:Connect(function(player)
	local s = sessions[player]
	if s then
		s.dirty = true
	end
end)
remotes.Parent = ReplicatedStorage

Players.PlayerAdded:Connect(onPlayer)
Players.PlayerRemoving:Connect(onLeave)
for _, player in ipairs(Players:GetPlayers()) do
	task.spawn(onPlayer, player)
end

game:BindToClose(function()
	closing = true
	for _, s in pairs(sessions) do
		task.spawn(save, s)
	end
	local limit = os.clock() + 25
	while pendingSaves > 0 and os.clock() < limit do
		task.wait(0.1)
	end
end)

while true do
	local dt = math.min(task.wait(TICK), 1)
	for _, s in pairs(sessions) do
		step(s, dt)
		flush(s)
		if s.canSave and os.clock() - s.lastSave > AUTOSAVE then
			s.lastSave = os.clock()
			task.spawn(save, s)
		end
	end
end
