--!strict
-- Le serveur décide de tout : production, ventes, achats, police, sauvegarde.
local Players = game:GetService("Players")
local ReplicatedStorage = game:GetService("ReplicatedStorage")
local MarketplaceService = game:GetService("MarketplaceService")
local RunService = game:GetService("RunService")
local Config = require(ReplicatedStorage.Shared.Config)
local World = require(script.Parent.World)
local Relief = require(script.Parent.Relief)
local Data = require(script.Parent.Data)
local Codes = require(script.Parent.Codes)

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
local PhoneEvent = remote("Phone") -- client -> serveur : accepter, négocier, refuser, annuler
local PlaceEvent = remote("Place") -- client -> serveur : poser ou déplacer une machine
local ReadyEvent = remote("Ready") -- client -> serveur : interface prête

-- ready : arrivé devant la base ; carried : dans les bras du joueur
type Order = { id: string, ends: number, quantity: number, ready: boolean, carried: boolean }
type Session = {
	player: Player, plot: World.Plot,
	cash: number, stock: number, bag: number, gold: number, heat: number, rebirths: number, total: number,
	levels: Config.Levels, missions: { Config.Mission },
	day: number, streak: number, welcome: { any }?,
	offers: { Config.Offer }, deal: Config.Offer?, nextOffer: number, offerId: number,
	sheets: number, ink: number, orders: { Order }, layout: Config.Layout, passes: { [string]: boolean },
	stats: { [string]: number }, trophies: { [string]: number }, codes: { string }, codeAt: number,
	talents: { [string]: number }, tired: { number }, tiredAt: number, wanted: number, wantedAt: number, broken: boolean, fixer: { time: number, wait: number, ready: number, model: Model? }?, wear: number, breakAt: number,
	paint: number, paintAt: number,
	play: number, playDay: number, gifts: number, riding: Model?, found: { number }, race: { gate: number, at: number }?, raceAt: number, raceBest: number, tills: { [string]: number },
	buffs: { [string]: number }, clothes: { [string]: number }, crowd: number, fame: number, throwAt: number, banned: { [number]: number },
	check: { shop: number, item: any, price: number, at: number, risk: number, zone: number, width: number, luck: number? }?,
	wageAt: number, receipts: { string }, box: Part?,
	printed: number, auto: number, lastHand: number, lastSave: number,
	raid: { left: number, car: Model, position: Vector3, trail: { Vector3 } }?,
	dirty: boolean, canSave: boolean, tutorial: number,
	cashStat: StringValue, rebirthStat: IntValue,
}

local plots, buyers, airport, dealers = World.build()
local night = false
local rush: number? = nil -- client à l'heure de pointe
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

-- la nuit et la pluie attirent moins l'attention
local function discretion(s: Session): number
	local worn = 0
	for _, value in pairs(s.clothes) do
		worn += if value == 2 then 1 else 0
	end
	return (1 - worn * Config.WEAR_HEAT) * (if night then Config.NIGHT_HEAT else 1) * (if Config.raining(workspace:GetServerTimeNow()) then Config.RAIN_HEAT else 1)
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
	return Config.inBase(p, s.levels.base)
end

local function snapshot(s: Session)
	local gift = Config.Gifts[s.gifts + 1]
	return {
		tired = s.tired, wanted = s.wanted, broken = s.broken, fixAt = if s.broken and s.fixer then s.fixer.ready else nil,
		paint = s.paint, stats = s.stats, trophies = s.trophies, night = night, riding = s.riding ~= nil, found = s.found, race = s.race, raceBest = s.raceBest, tills = s.tills,
		buffs = s.buffs, clothes = s.clothes, crowd = math.ceil(s.crowd), fame = math.ceil(s.fame),
		giftAt = if gift then workspace:GetServerTimeNow() + math.max(0, gift.at * 60 - s.play) else nil,
		cash = s.cash, stock = s.stock, bag = s.bag, gold = s.gold, heat = s.heat, rebirths = s.rebirths,
		levels = s.levels, missions = s.missions, rush = rush, offers = s.offers, deal = s.deal, raid = if s.raid then s.raid.left else nil, saving = s.canSave,
		sheets = s.sheets, ink = s.ink, orders = s.orders, layout = s.layout,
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

local function save(s: Session): boolean
	if not s.canSave then
		return false
	end
	local orders = {}
	for i, o in ipairs(s.orders) do
		orders[i] = { id = o.id, quantity = o.quantity }
	end
	s.lastSave = os.clock()
	pendingSaves += 1
	local ok = Data.save(s.player.UserId, {
		cash = s.cash, stock = s.stock, bag = s.bag, gold = s.gold, rebirths = s.rebirths, total = s.total,
		levels = table.clone(s.levels), tutorial = s.tutorial,
		missions = s.missions, day = s.day, streak = s.streak, seen = os.time(),
		wanted = s.wanted, talents = table.clone(s.talents), paint = s.paint, stats = table.clone(s.stats), trophies = table.clone(s.trophies), codes = table.clone(s.codes),
		play = s.play, playDay = s.playDay, gifts = s.gifts, found = table.clone(s.found), raceBest = s.raceBest, raceAt = s.raceAt, tills = table.clone(s.tills), clothes = table.clone(s.clothes), fame = s.fame,
		sheets = s.sheets, ink = s.ink, orders = orders, layout = table.clone(s.layout), receipts = table.clone(s.receipts),
	})
	Data.rank(s.player.UserId, s.total)
	pendingSaves -= 1
	return ok
end

local function signText(s: Session): string
	local crown = if s.levels.passVip > 0 then "👑 " else ""
	return `{crown}{Config.Bases[s.levels.base + 1].icon} {s.player.DisplayName} · {Config.rank(s.rebirths)}`
end

-- État des commandes affiché sur chaque machine et sur la pile de colis
local function refreshOrders(s: Session)
	local states: { [string]: string } = {}
	local waiting = 0
	for _, o in ipairs(s.orders) do
		states[o.id] = if o.carried then "porte" elseif o.ready then "pret" else "route"
		if o.ready and not o.carried then
			waiting += 1
		end
	end
	local before = s.plot.orders
	s.plot.orders = states
	for _, line in ipairs(Config.Lines) do
		if before[line.id] ~= states[line.id] then
			World.setGear(s.plot, line.id, s.levels[line.id])
		end
	end
	World.setParcels(s.plot, waiting)
	s.dirty = true
end

-- Carton visible dans les bras du joueur
local function refreshBox(s: Session)
	local carrying = false
	for _, o in ipairs(s.orders) do
		carrying = carrying or o.carried
	end
	if s.box then
		s.box:Destroy()
		s.box = nil
	end
	local root = rootOf(s.player)
	if carrying and root then
		local box = Instance.new("Part")
		box.Name = "Carton"
		box.Size = Vector3.new(2.6, 2, 2)
		box.Color = Color3.fromRGB(196, 150, 100)
		box.Material = Enum.Material.Cardboard
		box.CanCollide = false
		box.CanQuery = false
		box.Massless = true
		box.CFrame = root.CFrame * CFrame.new(0, 0.2, -2)
		local weld = Instance.new("WeldConstraint")
		weld.Part0 = root
		weld.Part1 = box
		weld.Parent = box
		box.Parent = root.Parent
		s.box = box
	end
end

local function applyLevels(s: Session)
	s.plot.layout, s.plot.paint, s.plot.rebirths = s.layout, s.paint, s.rebirths
	World.setBase(s.plot, s.levels.base)
	for _, line in ipairs(Config.Lines) do
		World.setGear(s.plot, line.id, s.levels[line.id])
	end
	World.setPrinters(s.plot, s.levels.imprimantes)
	World.setTeam(s.plot, s.levels)
	s.plot.sign.Text = signText(s)
	refreshOrders(s)
	refreshBox(s)
end

local function applyPasses(s: Session)
	for _, talent in ipairs(Config.Talents) do
		s.levels[talent.key] = s.talents[talent.key] or 0
	end
	s.levels.lingots = #s.found
	for _, pass in ipairs(Config.Passes) do
		s.levels[pass.key] = if s.passes[pass.key] then 1 else 0
	end
	refreshPlot(s)
	s.plot.sign.Text = signText(s)
	s.dirty = true
end

local function earn(s: Session, amount: number)
	s.cash += amount
	s.total += amount
	s.dirty = true
end

local function allMaxed(s: Session): boolean
	for id, level in pairs(s.levels) do
		if Config.cost(id, level, s.rebirths) then
			return false
		end
	end
	return true
end

-- Tire une mission d'un type différent de celles en cours
local function pickMission(s: Session): Config.Mission
	local used = {}
	for _, m in ipairs(s.missions) do
		used[m.kind] = true
	end
	local maxed = allMaxed(s)
	local options = {}
	for kind in pairs(Config.Missions) do
		if not used[kind] and not (kind == "ameliorer" and maxed) then
			table.insert(options, kind)
		end
	end
	return Config.newMission(options[math.random(#options)], s.levels, s.rebirths)
end

local function progress(s: Session, kind: string, amount: number)
	-- succès : compte tout depuis le début, à travers les renaissances
	local before = s.stats[kind] or 0
	s.stats[kind] = before + amount
	for _, trophy in ipairs(Config.Trophies) do
		if trophy.kind == kind then
			for _, goal in ipairs(trophy.goals) do
				if before < goal and before + amount >= goal then
					s.dirty = true
					notice(s, "trophy", `🏆 Succès : {trophy.name} ! Récompense sur l'ordinateur`)
				end
			end
		end
	end
	for i, m in ipairs(s.missions) do
		if m.kind == kind then
			m.done = math.min(m.goal, m.done + amount)
			s.dirty = true
			if m.done >= m.goal then
				local reward = Config.missionReward(m, s.levels, s.rebirths)
				earn(s, reward)
				notice(s, "mission", `Mission réussie ! +{Config.money(reward)}`)
				s.missions[i] = pickMission(s)
			elseif kind == "ameliorer" and allMaxed(s) then
				s.missions[i] = pickMission(s) -- plus rien à acheter
			end
			return
		end
	end
end

local function rollGold(s: Session, count: number, chance: number)
	if s.levels.passChance > 0 then
		chance *= 3
	end
	chance *= 1 + s.levels.talChance * 0.4
	local found = 0
	for _ = 1, count do
		if math.random() < chance then
			found += 1
		end
	end
	if found > 0 then
		s.gold += found
		progress(s, "or", found)
		notice(s, "gold", if found == 1 then "BILLET EN OR !" else `{found} BILLETS EN OR !`)
	end
end

local function buyBase(s: Session)
	local level = s.levels.base
	local cost = Config.cost("base", level, s.rebirths)
	if not cost then
		notice(s, "error", "Tu as déjà la meilleure base")
		return
	end
	if s.cash < cost then
		notice(s, "error", `Il te manque {Config.money(cost - s.cash)}`)
		return
	end
	s.cash -= cost
	s.levels.base = level + 1
	s.dirty = true
	World.setBase(s.plot, level + 1)
	s.plot.sign.Text = signText(s)
	progress(s, "ameliorer", 1)
	local info = Config.Bases[level + 2]
	notice(s, "base", `{info.icon} {string.upper(info.name)} !`, info.limit)
end

-- définies plus bas, avec les pannes
local callFixer: (Session) -> ()
local stepFixer: (Session, number) -> ()

-- Commandes et livraisons --------------------------------------------------------
local function findOrder(s: Session, id: string): Order?
	for _, o in ipairs(s.orders) do
		if o.id == id then
			return o
		end
	end
	return nil
end

local function order(s: Session, id: string, seconds: number, quantity: number)
	local wait = Config.deliveryTime(seconds, s.levels)
	table.insert(s.orders, { id = id, ends = workspace:GetServerTimeNow() + wait, quantity = quantity, ready = false, carried = false })
	refreshOrders(s)
end

local function stockOf(s: Session, id: string): number
	return if id == "feuilles" then s.sheets else s.ink
end

-- Renvoie un message si la commande est impossible
local function orderSupply(s: Session, id: string): string?
	local quantity, price = Config.pack(id, s.levels, s.rebirths)
	if findOrder(s, id) then
		return "Un paquet est déjà commandé"
	elseif stockOf(s, id) + quantity > quantity * Config.PACKS_MAX then
		return "Ta réserve est pleine"
	elseif s.cash < price then
		return `Il te manque {Config.money(price - s.cash)}`
	end
	s.cash -= price
	order(s, id, Config.SUPPLY_TIME, quantity)
	return nil
end

local function store(s: Session, o: Order)
	if o.id == "feuilles" then
		s.sheets += o.quantity
	else
		s.ink += o.quantity
	end
	table.remove(s.orders, table.find(s.orders, o))
end

local function collect(s: Session)
	if not near(s.player, s.plot.parcels.CFrame.Position, 16) then
		return
	end
	local supplies, machines = 0, 0
	for i = #s.orders, 1, -1 do
		local o = s.orders[i]
		if o.ready and not o.carried then
			if Config.Supplies[o.id] then
				store(s, o)
				supplies += 1
			else
				o.carried = true
				machines += 1
			end
		end
	end
	refreshOrders(s)
	refreshBox(s)
	if machines > 0 then
		notice(s, "buy", "🔧 Va installer ton matériel dans ta base")
	elseif supplies > 0 then
		notice(s, "buy", "Fournitures rangées !")
	end
end

local function install(s: Session, o: Order)
	local id = o.id
	local line = Config.LineById[id]
	local before = Config.tier(Config.realism(s.levels))
	table.remove(s.orders, table.find(s.orders, o))
	s.levels[id] += 1
	s.plot.orders[id] = nil
	World.setGear(s.plot, id, s.levels[id])
	refreshOrders(s)
	refreshBox(s)
	refreshPlot(s)
	local after = Config.tier(Config.realism(s.levels))
	if after > before then
		notice(s, "tier", Config.Tiers[after].name, after)
	else
		notice(s, "buy", `{line.icon} {line.names[s.levels[id] + 1]} : c'est installé !`)
	end
	notice(s, "spark", id)
end

local function place(s: Session, id: string, x: number, z: number, turn: number)
	local spot = { math.round(x), math.round(z), math.round(turn / 90) % 4 * 90 }
	local count = s.levels.imprimantes
	local isNew = id == "nouvelle"
	local parcel = if isNew then findOrder(s, "imprimantes") else nil
	if isNew then
		if not parcel or not parcel.carried then
			return
		end
		id = "imp" .. (count + 1)
	elseif Config.isPrinter(id) then
		if not s.layout[id] then
			return
		end
	elseif not Config.LineById[id] or id == "presse" then
		return
	end
	if not inside(s) then
		notice(s, "error", "Reviens dans ta base pour la poser")
		return
	end
	if not Config.canPlace(id, spot, s.levels.base, s.layout, count) then
		notice(s, "error", "Pas la place ici")
		return
	end
	s.layout[id] = spot
	if parcel then
		table.remove(s.orders, table.find(s.orders, parcel))
		s.levels.imprimantes += 1
		refreshOrders(s)
		refreshBox(s)
		refreshPlot(s)
		notice(s, "buy", "🖨️ Imprimante branchée : +15 % de vitesse")
	end
	if Config.isPrinter(id) then
		World.setPrinters(s.plot, s.levels.imprimantes)
	else
		World.placeStation(s.plot, id)
	end
	s.dirty = true
end

local function stepOrders(s: Session)
	local now = workspace:GetServerTimeNow()
	local helper = s.levels.magasinier > 0 and s.levels.greve == 0
	local changed = false
	for i = #s.orders, 1, -1 do
		local o = s.orders[i]
		if not o.ready and now >= o.ends then
			o.ready = true
			changed = true
			if not (helper and Config.Supplies[o.id]) then
				notice(s, "parcel", "📦 Un colis est arrivé devant ta base")
			end
		end
		if o.ready and helper and Config.Supplies[o.id] then
			store(s, o)
			changed = true
		end
	end
	if helper then
		for id in pairs(Config.Supplies) do
			if stockOf(s, id) < Config.capacity(s.levels) * 2 and not findOrder(s, id) then
				orderSupply(s, id)
			end
		end
	end
	if changed then
		refreshOrders(s)
	end
end

local function stepWages(s: Session)
	if os.clock() - s.wageAt < Config.WAGE_EVERY then
		return
	end
	s.wageAt = os.clock()
	local workers = Config.workers(s.levels)
	if workers == 0 then
		return
	end
	local wages = math.floor(workers * Config.cargo(s.levels, s.rebirths) * Config.WAGE)
	local strike = if s.cash < wages then 1 else 0
	if strike == 0 then
		s.cash -= wages
	else
		notice(s, "error", `Tes employés font grève : il faut {Config.money(wages)} de salaires`)
	end
	if strike ~= s.levels.greve then
		s.levels.greve = strike
		World.setTeam(s.plot, s.levels)
		refreshPlot(s)
	end
	s.dirty = true
end

local function grantProduct(s: Session, product)
	local amount = math.floor(product.cargos * Config.cargo(s.levels, s.rebirths))
	s.cash += amount -- argent acheté : ne compte pas dans le classement
	s.dirty = true
	notice(s, "sell", `+{Config.money(amount)}`)
end

-- Dans Studio, un pass ou un produit sans id est donné gratuitement pour pouvoir tester
local function tryFree(s: Session, key: string)
	if not RunService:IsStudio() then
		notice(s, "error", "Bientôt disponible !")
		return
	end
	for _, pass in ipairs(Config.Passes) do
		if pass.key == key and pass.id == 0 then
			s.passes[key] = true
			applyPasses(s)
			notice(s, "buy", `{pass.icon} {pass.name} activé (test Studio)`)
		end
	end
	for _, product in ipairs(Config.Products) do
		if product.key == key and product.id == 0 then
			grantProduct(s, product)
		end
	end
end

-- Trottinette ------------------------------------------------------------------
local function buffed(s: Session, id: string): boolean
	return (s.buffs[id] or 0) > workspace:GetServerTimeNow()
end
local function walkSpeed(s: Session): number
	return Config.WALK_SPEED * (if buffed(s, "sandwich") then Config.SNACK_SPEED else 1)
end

local function setRiding(s: Session, on: boolean)
	if s.riding then
		s.riding:Destroy()
		s.riding = nil
	end
	local root = rootOf(s.player)
	local humanoid = root and (root.Parent :: Instance):FindFirstChildOfClass("Humanoid")
	if root and humanoid then
		local level = math.clamp(s.levels.trottinette, 1, #Config.Rides)
		humanoid.WalkSpeed = if on then Config.Rides[level].speed else walkSpeed(s)
		if on then
			s.riding = World.ride(root, level)
		end
	end
	s.dirty = true
end

local function claimTrophy(s: Session, kind: string)
	for _, trophy in ipairs(Config.Trophies) do
		local done = s.trophies[kind] or 0
		local goal = trophy.goals[done + 1]
		if trophy.kind == kind and goal and (s.stats[kind] or 0) >= goal then
			s.trophies[kind] = done + 1
			local reward = math.floor(Config.TrophyRewards[done + 1] * Config.cargo(s.levels, s.rebirths))
			earn(s, reward)
			notice(s, "sell", `+{Config.money(reward)}`)
			return
		end
	end
end

local function learn(s: Session, key: string)
	for _, talent in ipairs(Config.Talents) do
		if talent.key == key then
			local level = s.talents[key] or 0
			if level >= Config.TALENT_MAX then
				notice(s, "error", "Talent déjà au maximum")
			elseif Config.talentPoints(s.levels, s.rebirths) < 1 then
				notice(s, "error", "Change d'identité à l'aéroport pour gagner un point")
			else
				s.talents[key] = level + 1
				applyPasses(s)
				notice(s, "buy", `{talent.icon} {talent.name} : {Config.talentText(talent, level + 1)}`)
			end
		end
	end
end

local function repaint(s: Session)
	if os.clock() - s.paintAt < 0.4 then
		return
	end
	s.paintAt = os.clock()
	s.paint = s.paint % #Config.Paints + 1
	if Config.Paints[s.paint].vip and s.levels.passVip == 0 then
		s.paint = 1
	end
	s.plot.paint = s.paint
	World.setBase(s.plot, s.levels.base)
	s.dirty = true
end

local function claimGift(s: Session)
	local gift = Config.Gifts[s.gifts + 1]
	if not gift then
		notice(s, "error", "Plus de cadeau aujourd'hui, reviens demain !")
	elseif s.play < gift.at * 60 then
		notice(s, "error", "Ton cadeau n'est pas encore prêt")
	else
		s.gifts += 1
		local reward = math.floor(gift.cargos * Config.cargo(s.levels, s.rebirths) * (if s.levels.passVip > 0 then 2 else 1))
		earn(s, reward)
		notice(s, "sell", `+{Config.money(reward)}`)
	end
end

local function useCode(s: Session, raw: string)
	if os.clock() - s.codeAt < 1 then -- empêche d'essayer des milliers de codes
		return
	end
	s.codeAt = os.clock()
	local code = string.upper((string.gsub(raw, "%s", "")))
	local gift = Codes[code]
	if not gift then
		notice(s, "error", "Ce code n'existe pas")
	elseif table.find(s.codes, code) then
		notice(s, "error", "Tu as déjà utilisé ce code")
	else
		table.insert(s.codes, code)
		local supplies = gift.packs * Config.pack("feuilles", s.levels, s.rebirths)
		s.sheets += supplies
		s.ink += supplies
		local reward = math.floor(gift.cargos * Config.cargo(s.levels, s.rebirths))
		earn(s, reward)
		notice(s, "sell", `+{Config.money(reward)}`)
		notice(s, "buy", "🎟️ Code accepté !")
	end
end

local function buy(s: Session, id: string)
	if string.sub(id, 1, 7) == "succes:" then
		claimTrophy(s, string.sub(id, 8))
		return
	elseif string.sub(id, 1, 5) == "code:" then
		useCode(s, string.sub(id, 6, 40))
		return
	elseif string.sub(id, 1, 7) == "talent:" then
		learn(s, string.sub(id, 8))
		return
	elseif id == "peinture" then
		repaint(s)
		return
	elseif id == "reparateur" then
		callFixer(s)
		return
	elseif id == "cadeau" then
		claimGift(s)
		return
	elseif id == "rouler" then
		if s.levels.trottinette == 0 then
			notice(s, "error", "Achète d'abord un véhicule sur l'ordinateur")
		elseif s.raid then
			notice(s, "error", "Pas de véhicule pendant une descente !")
		else
			setRiding(s, s.riding == nil)
		end
		return
	end
	if string.sub(id, 1, 5) == "robux" then
		tryFree(s, string.sub(id, 7))
		return
	elseif id == "base" then
		buyBase(s)
		return
	elseif Config.Supplies[id] then
		local problem = orderSupply(s, id)
		if problem then
			notice(s, "error", problem)
		else
			notice(s, "buy", `🚚 {Config.Supplies[id].title} : livraison en route`)
		end
		return
	end
	local item = Config.LineById[id] or Config.Counters[id]
	if not item then
		return
	end
	local level = s.levels[id]
	local cost = Config.cost(id, level, s.rebirths)
	if not cost then
		notice(s, "error", "Déjà au niveau maximum")
		return
	end
	local blocked = Config.blockedBy(id, level, s.levels.base)
	if blocked then
		notice(s, "error", `Ta base est trop petite. Il te faut : {blocked}`)
		return
	end
	if findOrder(s, id) then
		notice(s, "error", "Déjà commandé : récupère et installe d'abord le colis")
		return
	end
	if s.cash < cost then
		notice(s, "error", `Il te manque {Config.money(cost - s.cash)}`)
		return
	end
	s.cash -= cost
	s.tutorial = math.max(s.tutorial, 3)
	s.dirty = true
	if Config.LineById[id] then
		order(s, id, Config.DeliveryTimes[level + 1], 1)
		notice(s, "buy", `🚚 {item.icon} {item.names[level + 2]} : livraison en route`)
	elseif id == "imprimantes" then
		order(s, id, Config.PRINTER_TIME, 1)
		notice(s, "buy", "🚚 Imprimante d'appoint : livraison en route")
	elseif id == "reglages" then
		s.levels[id] = level + 1
		notice(s, "buy", `🎛️ {Config.effect(id, level + 1)}`)
	elseif id == "trottinette" then
		s.levels[id] = level + 1
		if s.riding then
			setRiding(s, true) -- passe tout de suite sur le nouveau
		end
		local ride = Config.Rides[level + 1]
		notice(s, "buy", `{ride.icon} {ride.name} ! Touche V ou bouton ROULER`)
	elseif s.tills[id] then
		s.levels[id] = level + 1
		notice(s, "buy", if level == 0 then `{item.icon} {item.title} : il est à toi ! Relève la caisse sur place` else `{item.icon} {item.title} niveau {level + 1}`)
	else -- employé : commence tout de suite
		s.levels[id] = level + 1
		World.setTeam(s.plot, s.levels)
		refreshPlot(s)
		notice(s, "buy", `{item.icon} {item.title} embauché !`)
	end
	progress(s, "ameliorer", 1)
end

local function endRaid(s: Session)
	if s.raid then
		s.raid.car:Destroy()
		s.raid = nil
	end
	s.heat = 0
	s.dirty = true
end

local function raidFine(s: Session): number
	return Config.RAID_FINE + s.wanted * Config.WANTED_FINE
end

local function caught(s: Session)
	local fine = math.floor(s.cash * raidFine(s))
	s.cash -= fine
	s.bag, s.gold = 0, 0
	endRaid(s)
	notice(s, "caught", `Attrapé par la police ! Amende de {Config.money(fine)}`)
end

local ringRoad = Config.roadPath(1, 20)
local function farRoad(here: Vector3): Vector3
	local best, score = ringRoad[1], math.huge
	for _, p in ipairs(ringRoad) do
		local off = math.abs((p - here).Magnitude - Config.POLICE_FAR)
		if off < score then
			best, score = p, off
		end
	end
	return best
end

local function startRaid(s: Session)
	local root = rootOf(s.player)
	if s.raid or not root then
		return
	end
	-- la voiture arrive par l'avenue, à l'opposé du chemin de fuite montré par la flèche
	local here = root.CFrame.Position * Vector3.new(1, 0, 1)
	local home = s.plot.cf.Position
	local street = math.sign(here.Z) * 90
	local onStreet = math.abs(here.Z) > 70 -- rue résidentielle plutôt qu'avenue
	local toward = if onStreet and math.sign(home.Z) == math.sign(here.Z) then home.X else Config.streetBetween(here.X, home.X)
	local side = if toward > here.X then -1 else 1
	s.wanted = math.min(Config.WANTED_MAX, s.wanted + 1)
	s.wantedAt = os.clock()
	local position = Vector3.new(here.X + side * Config.POLICE_START, 0, if onStreet then street elseif here.Z > 0 then 16 else -16)
	local dir = Vector3.new(side, 0, 0)
	if math.abs(here.X) > Config.City.X or math.abs(here.Z) > Config.City.Z then
		-- en pleine vallée : elle arrive de loin, par la route
		position = farRoad(here)
		dir = (position - here).Unit
	end
	local car = World.policeCar()
	car:SetAttribute("Cible", s.player.UserId)
	local start = CFrame.lookAt(position + Vector3.new(0, 2, 0), position + Vector3.new(0, 2, 0) - dir)
	;(car.PrimaryPart :: BasePart).CFrame = start
	car:SetAttribute("But", start)
	car.Parent = workspace
	if s.riding then
		setRiding(s, false)
	end
	s.raid = { left = Config.RAID_TIME, car = car, position = position, trail = { here } }
	s.dirty = true
	notice(s, "raid", "POLICE ! Rentre vite dans ta base !")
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
		progress(s, "semer", 1)
		return
	end
	if not root then
		return
	end
	local target = root.CFrame.Position * Vector3.new(1, 0, 1)
	if (target - raid.position).Magnitude < 7 then
		caught(s)
		return
	end
	-- elle suit la trace du joueur : elle prend donc les rues, pas les murs
	local trail = raid.trail
	if #trail == 0 or (target - trail[#trail]).Magnitude > 4 then
		table.insert(trail, target)
	end
	local budget = math.max(walkSpeed(s) + 1, Config.POLICE_SPEED * (if buffed(s, "radio") then 0.9 else 1)) * dt -- toujours plus vite qu'un piéton
	local heading: Vector3? = nil
	while budget > 0 and #trail > 0 do
		local gap = trail[1] - raid.position
		if gap.Magnitude > 0.01 then
			heading = gap.Unit
		end
		if gap.Magnitude <= budget then
			raid.position = trail[1]
			budget -= gap.Magnitude
			table.remove(trail, 1)
		else
			raid.position += gap.Unit * budget
			budget = 0
		end
	end
	if heading then
		local ground = math.max(0, Relief.height(raid.position.X, raid.position.Z))
		local eye = raid.position + Vector3.new(0, 2 + ground, 0)
		raid.car:SetAttribute("But", CFrame.lookAt(eye, eye + heading)) -- chaque client y glisse en douceur
	end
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
	local units = count + s.gold * (Config.GOLD_VALUE - 1)
	-- à l'heure de pointe, le client n'est jamais lassé
	local tired = if rush == index then 0 else s.tired[index]
	local mult = buyer.mult * (if rush == index then Config.RUSH_MULT else 1) * (1 - tired * Config.TIRED) * (1 + s.fame * Config.FAME_BONUS)
	local gain = math.floor(units * Config.billValue(s.levels, s.rebirths) * mult)
	s.bag, s.gold = 0, 0
	earn(s, gain)
	s.heat = math.min(Config.HEAT_MAX, s.heat + Config.heatGain(buyer, s.levels, count, s.wanted) * discretion(s))
	s.tutorial = math.max(s.tutorial, 2)
	s.dirty = true
	notice(s, "sell", `+{Config.money(gain)}`, count)
	if tired >= 2 then
		notice(s, "error", `{buyer.name} se lasse : -{math.round(tired * Config.TIRED * 100)} %. Essaie un autre client`)
	end
	s.tired[index] = math.min(Config.TIRED_MAX, s.tired[index] + 1)
	progress(s, "vendre", count)
	progress(s, "gagner", gain)
	if rush == index then
		progress(s, "pointe", 1)
	end
	if s.heat >= Config.HEAT_MAX then
		startRaid(s)
	end
end

-- Téléphone ------------------------------------------------------------------
local function newOffer(s: Session)
	local realism = Config.realism(s.levels)
	local mult = 1
	for _, buyer in ipairs(Config.Buyers) do
		if realism >= buyer.min then
			mult = math.max(mult, buyer.mult)
		end
	end
	local used = {}
	for _, o in ipairs(s.offers) do
		used[o.contact] = true
	end
	local contact = math.random(#Config.Contacts)
	while used[contact] do
		contact = contact % #Config.Contacts + 1
	end
	local trust = math.random(#Config.Trust)
	local spot = math.random(#Config.DealSpots)
	local count = math.max(5, math.floor(Config.capacity(s.levels) * math.random(40, 100) / 100))
	s.offerId += 1
	table.insert(s.offers, {
		id = s.offerId, contact = contact, line = math.random(#Config.OfferLines), trust = trust,
		spot = spot, count = count, haggled = false,
		price = math.floor(count * Config.billValue(s.levels, s.rebirths) * mult * Config.Trust[trust].bonus * (Config.DealSpots[spot].far or 1)),
		ends = workspace:GetServerTimeNow() + Config.OFFER_TIME,
	})
	s.dirty = true
	notice(s, "phone", `{Config.Contacts[contact].icon} {Config.Contacts[contact].name} t'a envoyé une offre`)
end

local function stepPhone(s: Session)
	local now = workspace:GetServerTimeNow()
	for i = #s.offers, 1, -1 do
		if now > s.offers[i].ends then
			table.remove(s.offers, i)
			s.dirty = true
		end
	end
	if s.deal and now > s.deal.ends then
		s.deal = nil
		s.dirty = true
		notice(s, "error", "Trop tard, ton contact est parti")
	end
	-- le téléphone sonne une fois le tutoriel fini
	if s.tutorial >= 3 and now >= s.nextOffer then
		s.nextOffer = now + Config.OFFER_EVERY
		if #s.offers < Config.OFFER_MAX and not s.deal then
			newOffer(s)
		end
	end
end

local function phone(s: Session, action: string, id: any)
	if action == "annuler" then
		if s.deal then
			s.deal = nil
			s.dirty = true
			notice(s, "error", "Contrat annulé")
		end
		return
	end
	local index
	for i, o in ipairs(s.offers) do
		if o.id == id then
			index = i
		end
	end
	if not index then
		return
	end
	local offer = s.offers[index]
	s.dirty = true
	if action == "refuser" then
		table.remove(s.offers, index)
	elseif action == "accepter" and not s.deal then
		s.offers = {}
		offer.ends = workspace:GetServerTimeNow() + Config.DEAL_TIME
		s.deal = offer
		notice(s, "deal", `Rendez-vous : {Config.DealSpots[offer.spot].name}`)
	elseif action == "negocier" and not offer.haggled then
		offer.haggled = true
		if math.random() < Config.HAGGLE_CHANCE then
			offer.price = math.floor(offer.price * Config.HAGGLE_BONUS)
			notice(s, "deal", "« D'accord, mais c'est mon dernier prix. »")
		else
			table.remove(s.offers, index)
			notice(s, "error", "« Tu te moques de moi ? Oublie. »")
		end
	end
end

local function deliver(s: Session, spot: number)
	if not near(s.player, dealers[spot].position, 20) then
		return
	end
	local deal = s.deal
	if s.raid then
		notice(s, "error", "Pas maintenant, la police arrive !")
		return
	end
	if not deal then
		notice(s, "error", "« On se connaît ? » Accepte d'abord une offre au téléphone.")
		return
	end
	if deal.spot ~= spot then
		notice(s, "error", `Mauvais endroit ! Va à : {Config.DealSpots[deal.spot].name}`)
		return
	end
	if s.bag < deal.count then
		notice(s, "error", `Il manque {deal.count - s.bag} billets dans ton sac`)
		return
	end
	s.deal = nil
	s.nextOffer = workspace:GetServerTimeNow() + Config.OFFER_EVERY / 2
	s.dirty = true
	if math.random() < Config.Trust[deal.trust].trap then
		s.heat = Config.HEAT_MAX
		notice(s, "error", "C'était un piège ! Ton contact est un policier !")
		startRaid(s)
		return
	end
	s.bag -= deal.count
	s.gold = math.min(s.gold, s.bag) -- on garde les billets en or tant qu'il reste de la place
	earn(s, deal.price)
	-- un contrat inquiète la police mais ne déclenche pas la descente à lui seul
	s.heat = math.min(Config.HEAT_MAX - 1, s.heat + Config.DEAL_HEAT * (1 - Config.LAWYER * s.levels.avocat) * Config.lookout(s.levels) * discretion(s))
	notice(s, "sell", `+{Config.money(deal.price)}`, deal.count)
	progress(s, "contrat", 1)
	progress(s, "vendre", deal.count)
	progress(s, "gagner", deal.price)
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
	s.cash, s.stock, s.bag, s.gold, s.heat = 0, 0, 0, 0, 0
	s.printed, s.auto = 0, 0
	s.wanted, s.broken, s.wear = 0, false, 0
	World.setBroken(s.plot, false)
	if s.fixer then
		s.fixer.time = math.huge -- il repart au prochain passage
	end
	s.offers, s.deal = {}, nil
	s.levels = Config.newLevels()
	s.orders, s.layout = {}, {}
	s.sheets, s.ink = Config.START_SUPPLIES, Config.START_SUPPLIES
	-- nouveaux objectifs et récompenses adaptés au niveau de départ
	s.missions = {}
	for i, kind in ipairs(Config.FirstMissions) do
		s.missions[i] = Config.newMission(kind, s.levels, s.rebirths)
	end
	s.buffs, s.crowd = {}, 0
	setRiding(s, false)
	s.race = nil
	for id in pairs(s.tills) do
		s.tills[id] = 0
	end
	applyLevels(s)
	applyPasses(s)
	s.cash = Config.StartCash[s.levels.talDepart + 1]
	notice(s, "rebirth", `Nouvelle identité ! Gains x{1 + s.rebirths} et 1 point de talent. Rang : {Config.rank(s.rebirths)}`)
	task.spawn(save, s)
end

-- Temps de jeu du jour, pour les cadeaux de présence
local function stepGifts(s: Session, dt: number)
	local today = os.time() // 86400
	if s.playDay ~= today then
		s.playDay, s.play, s.gifts = today, 0, 0
		s.dirty = true
	end
	local gift = Config.Gifts[s.gifts + 1]
	local before = s.play
	s.play += dt
	if gift and before < gift.at * 60 and s.play >= gift.at * 60 then
		s.dirty = true
		notice(s, "parcel", "🎁 Un cadeau t'attend sur l'ordinateur !")
	end
end

-- Difficulté : clients lassés, étoiles de recherche et pannes
local function stepTrouble(s: Session)
	if os.clock() - s.tiredAt > Config.TIRED_TIME then
		s.tiredAt = os.clock()
		for i, value in ipairs(s.tired) do
			if value > 0 then
				s.tired[i] = value - 1
				s.dirty = true
			end
		end
	end
	if s.wanted > 0 and not s.raid and os.clock() - s.wantedAt > Config.WANTED_TIME then
		s.wantedAt = os.clock()
		s.wanted -= 1
		s.dirty = true
	end
	if not s.broken and s.levels.base >= Config.BREAK_BASE and s.wear > s.breakAt then
		s.broken = true
		s.dirty = true
		World.setBroken(s.plot, true)
		notice(s, "broken", "⚠️ La presse est en panne ! Appelle un réparateur")
	end
end

local WALK = 4 -- secondes de marche entre la rue et la presse

local function dismissFixer(s: Session)
	if s.fixer then
		if s.fixer.model then
			s.fixer.model:Destroy()
		end
		s.fixer = nil
	end
end

stepFixer = function(s: Session, dt: number)
	local f = s.fixer
	if not f then
		return
	end
	f.time += dt
	local t = f.time - f.wait
	if t < 0 then
		return
	end
	local model = f.model
	if not model then
		model = World.fixer(s.plot)
		f.model = model
	end
	if t >= WALK + Config.FIXER_WORK and s.broken then
		s.broken, s.wear, s.breakAt = false, 0, math.random(Config.BREAK_MIN, Config.BREAK_MAX)
		World.setBroken(s.plot, false)
		s.dirty = true
		notice(s, "buy", "🔧 La presse est réparée !")
		notice(s, "spark", "presse")
	end
	local out = t - WALK - Config.FIXER_WORK
	if out >= WALK then
		dismissFixer(s)
		return
	end
	World.moveFixer(s.plot, model :: Model, if out > 0 then 1 - out / WALK else math.min(1, t / WALK), out > 0, f.time)
end

callFixer = function(s: Session)
	if not s.broken or s.fixer then
		return
	end
	-- s'il manque de l'argent, il prend ce qu'il y a : on ne reste jamais bloqué
	local price = math.min(s.cash, Config.fixerPrice(s.levels, s.rebirths))
	s.cash -= price
	local wait = Config.deliveryTime(Config.FIXER_WAIT, s.levels)
	s.fixer = { time = 0, wait = wait, ready = workspace:GetServerTimeNow() + wait + WALK + Config.FIXER_WORK, model = nil }
	s.plot.repairPrompt.Enabled = false
	s.dirty = true
	notice(s, "parcel", `🚐 Le réparateur arrive ({Config.money(price)})`)
end

local function stepIngots(s: Session)
	local root = rootOf(s.player)
	if not root or #s.found >= #Config.Ingots then
		return
	end
	for i, position in ipairs(World.ingots) do
		if (root.CFrame.Position - position).Magnitude < 7 and not table.find(s.found, i) then
			table.insert(s.found, i)
			s.levels.lingots = #s.found
			progress(s, "lingot", 1)
			refreshPlot(s)
			s.dirty = true
			notice(s, "trophy", `🪙 Lingot caché {#s.found}/{#Config.Ingots} ! Tes billets valent +{#s.found * 2} % pour toujours`)
			notice(s, "spark", "lingot")
			task.spawn(save, s)
		end
	end
end

-- Course : passer les étapes dans l'ordre et revenir au départ
local gates, raceLength = Config.raceGates()
local function startRace(s: Session)
	if s.raid then
		notice(s, "error", "Pas de course pendant une descente !")
	elseif s.levels.trottinette == 0 then
		notice(s, "error", "Il te faut un véhicule pour courir")
	else
		if not s.riding then
			setRiding(s, true)
		end
		s.race = { gate = 2, at = workspace:GetServerTimeNow() }
		s.dirty = true
		notice(s, "rush", "🏁 Partez ! Suis les portes jusqu'au retour")
	end
end
local function stepRace(s: Session)
	local race = s.race
	if not race then
		return
	end
	local time = workspace:GetServerTimeNow() - race.at
	if s.raid or not s.riding or time > raceLength / 20 then
		s.race = nil
		s.dirty = true
		notice(s, "error", if s.raid then "Course annulée : la police arrive !" elseif s.riding then "Course terminée : trop lent" else "Course annulée : tu es descendu du véhicule")
		return
	end
	local root = rootOf(s.player)
	local goal = gates[(race.gate - 1) % #gates + 1]
	if not root or ((root.CFrame.Position - goal) * Vector3.new(1, 0, 1)).Magnitude > 26 then
		return
	end
	s.dirty = true
	if race.gate <= #gates then
		race.gate += 1
		notice(s, "spark", "etape")
		return
	end
	s.race = nil
	local speed = raceLength / time
	if speed > Config.Rides[#Config.Rides].speed * 1.25 then
		return -- plus vite que la meilleure voiture : téléportation
	end
	local clock = string.format("%d:%02d", time // 60, time % 60)
	local record = s.raceBest == 0 or time < s.raceBest
	if record then
		s.raceBest = time
	end
	for _, medal in ipairs(Config.Medals) do
		if speed >= medal.speed then
			progress(s, "course", 1)
			if os.time() < s.raceAt then
				notice(s, "mission", `{medal.icon} {medal.name} en {clock} ! Prochaine récompense dans {math.ceil((s.raceAt - os.time()) / 60)} min`)
			else
				s.raceAt = os.time() + Config.RACE_COOLDOWN
				local reward = math.floor(medal.reward * Config.cargo(s.levels, s.rebirths))
				earn(s, reward)
				notice(s, "mission", `{medal.icon} {medal.name} en {clock}{if record then ", record" else ""} ! +{Config.money(reward)}`)
			end
			return
		end
	end
	notice(s, "mission", `🏁 Arrivé en {clock}. Trop lent pour une médaille`)
end

-- Magasins : payer en faux billets, pendant que le vendeur contrôle
local function findItem(id: string): (number?, any)
	for i, shop in ipairs(Config.Shops) do
		for _, item in ipairs(shop.items) do
			if item.id == id then
				return i, item
			end
		end
	end
	return nil, nil
end
local function takeBills(s: Session, count: number)
	s.bag -= count
	s.gold = math.min(s.gold, s.bag) -- les billets en or partent en dernier
	s.dirty = true
end
local function dress(s: Session)
	if s.player.Character then
		World.dress(s.player.Character, s.clothes)
	end
end
local function shopBuy(s: Session, id: string)
	local index, item = findItem(id)
	if not index or s.check or not near(s.player, Config.Shops[index].pos, Config.SHOP_RANGE) then
		return
	end
	local now = workspace:GetServerTimeNow()
	local shop = Config.Shops[index]
	if s.clothes[id] then
		if os.clock() < s.throwAt then
			return
		end
		s.throwAt = os.clock() + 0.4
		s.clothes[id] = if s.clothes[id] == 2 then 1 else 2
		s.dirty = true
		dress(s)
		return
	elseif s.raid then
		notice(s, "error", "Pas maintenant, la police arrive !")
		return
	elseif (s.banned[index] or 0) > now then
		notice(s, "error", `« Toi, dehors ! » Reviens dans {math.ceil(s.banned[index] - now)} s`)
		return
	end
	local price = Config.shopPrice(item, s.levels)
	if s.bag < price then
		notice(s, "error", `Il te faut {price} billets dans ton sac`)
		return
	end
	takeBills(s, price)
	local check = Config.Checks[Config.checkOf(index, now)]
	local risk = Config.checkRisk(check, Config.realism(s.levels))
	local width = math.clamp(0.3 - risk * 0.16, 0.12, 0.3) * (if buffed(s, "gadget") then 2 else 1)
	local zone = width / 2 + math.random() * (1 - width)
	s.check = { shop = index, item = item, price = price, at = now, risk = risk, zone = zone, width = width, luck = nil }
	notice(s, "controle", `{check.icon} {shop.clerk} {check.name}...`, { at = now, zone = zone, width = width })
end
-- at : position du curseur annoncée par le joueur, acceptée si elle est plausible
local function distractClerk(s: Session, at: number?)
	local check = s.check
	if not check or check.luck or not at then
		return
	end
	local time = workspace:GetServerTimeNow() - check.at
	local plausible = false
	for back = -0.2, 0.8, 0.05 do
		plausible = plausible or math.abs(Config.cursorAt(time - back) - at) < 0.05
	end
	check.luck = if plausible and math.abs(at - check.zone) <= check.width / 2 + 0.005 then 0.2 else 1.35
end
local function stepShops(s: Session)
	local check = s.check
	local now = workspace:GetServerTimeNow()
	for id, ends in pairs(s.buffs) do
		if ends <= now then
			s.buffs[id] = nil
			s.dirty = true
			if id == "sandwich" and not s.riding then
				setRiding(s, false)
			end
		end
	end
	s.levels.cafe = if s.buffs.cafe then 1 else 0
	-- sans réponse, on laisse au message du joueur le temps d'arriver
	if not check or now - check.at < Config.CHECK_TIME + (if check.luck then 0 else 0.8) then
		return
	end
	s.check = nil
	local shop, item = Config.Shops[check.shop], check.item
	if not near(s.player, shop.pos, Config.SHOP_RANGE + 6) or s.raid then
		notice(s, "verdict", "Tu es parti sans tes billets ni ton achat", false)
		return
	end
	if math.random() < math.min(0.95, check.risk * (check.luck or 1)) then
		s.banned[check.shop] = now + Config.SHOP_BAN
		s.heat = math.min(Config.HEAT_MAX, s.heat + Config.CAUGHT_HEAT * discretion(s))
		s.dirty = true
		notice(s, "verdict", `« C'est un faux ! » {shop.clerk} garde tes {check.price} billets et te dénonce`, false)
		if s.heat >= Config.HEAT_MAX then
			startRaid(s)
		end
		return
	end
	if item.wear then
		s.clothes[item.id] = 2
		dress(s)
	elseif item.time then
		s.buffs[item.id] = now + item.time
		if item.id == "sandwich" and not s.riding then
			setRiding(s, false)
		end
	else
		s.fame = math.min(100, s.fame + 15)
		local root = rootOf(s.player)
		if root then
			NoticeEvent:FireAllClients("artifice", "", root.CFrame.Position)
		end
	end
	s.dirty = true
	progress(s, "achat", 1)
	notice(s, "verdict", `{item.icon} {item.name} : {shop.clerk} n'a rien vu !`, true)
end

-- Fontaine : la foule grossit tant qu'on reste, et finit par attirer la police
local function throwBills(s: Session)
	if s.raid then
		notice(s, "error", "Pas maintenant, la police arrive !")
		return
	elseif os.clock() < s.throwAt then
		return
	end
	local count = math.max(1, math.ceil(Config.capacity(s.levels) * Config.THROW_SHARE))
	if s.bag < count then
		notice(s, "error", `Il te faut {count} billets dans ton sac`)
		return
	end
	s.throwAt = os.clock() + 0.4
	takeBills(s, count)
	s.crowd += Config.THROW_CROWD
	s.fame = math.min(100, s.fame + Config.THROW_FAME)
	progress(s, "don", count)
	local root = rootOf(s.player)
	if root then
		NoticeEvent:FireAllClients("billets", "", root.CFrame.Position)
	end
end
local function stepCrowd(s: Session, dt: number)
	local crowd, fame = math.ceil(s.crowd), math.ceil(s.fame)
	s.fame = math.max(0, s.fame - Config.FAME_FADE * dt)
	if s.crowd > 0 then
		if s.raid then
			s.crowd = 0
		elseif near(s.player, Vector3.zero, Config.CROWD_RANGE) then
			s.crowd += Config.CROWD_GROW * dt
			if s.crowd >= 100 then
				s.crowd = 0
				startRaid(s)
			end
		else
			s.crowd = math.max(0, s.crowd - Config.CROWD_FADE * dt)
		end
	end
	if math.ceil(s.crowd) ~= crowd or math.ceil(s.fame) ~= fame then
		s.dirty = true
	end
end

-- Commerces : la caisse se remplit, puis il faut passer la relever
local function stepFronts(s: Session, dt: number)
	for _, f in ipairs(Config.Fronts) do
		local level = s.levels[f.id]
		if level > 0 then
			local rate = Config.frontRate(f, level, s.rebirths)
			local full, had = rate * Config.TILL_MINUTES, s.tills[f.id]
			if had < full then
				s.tills[f.id] = math.min(full, had + rate * dt / 60)
				if s.tills[f.id] >= full then
					s.dirty = true
					notice(s, "phone", `{Config.Counters[f.id].icon} {Config.Counters[f.id].title} : la caisse est pleine, passe la relever !`)
				end
			end
		end
	end
end
local function openTill(s: Session, id: string)
	local info = Config.Counters[id]
	local amount = math.floor(s.tills[id])
	if s.levels[id] == 0 then
		notice(s, "error", `{info.icon} {info.title} : à acheter sur l'ordinateur, onglet Équipe`)
	elseif amount < 1 then
		notice(s, "error", "La caisse est vide, reviens plus tard")
	else
		s.tills[id] = 0
		earn(s, amount)
		progress(s, "caisse", 1)
		notice(s, "mission", `{info.icon} Caisse relevée : +{Config.money(amount)}`)
	end
end

local function step(s: Session, dt: number)
	stepFronts(s, dt)
	stepShops(s)
	stepCrowd(s, dt)
	stepIngots(s)
	stepRace(s)
	stepTrouble(s)
	stepFixer(s, dt)
	stepGifts(s, dt)
	stepPhone(s)
	stepOrders(s)
	stepWages(s)
	local capacity = Config.capacity(s.levels)
	local before = s.stock
	local possible = math.min(capacity - s.stock, s.sheets, s.ink)
	if possible > 0 and not s.broken then
		s.wear += dt
		s.printed += dt / Config.interval(s.levels)
		local whole = math.floor(s.printed)
		s.printed -= whole
		local made = math.min(whole, possible)
		s.stock += made
		s.sheets -= made
		s.ink -= made
		if made > 0 and (s.sheets == 0 or s.ink == 0) then
			notice(s, "error", if s.sheets == 0 then "Plus de feuilles ! Commandes-en sur l'ordinateur" else "Plus d'encre ! Commandes-en sur l'ordinateur")
		end
	end
	-- livreur : vend une partie du stock au prix normal, sans attirer la police
	if s.levels.livreur > 0 then
		s.auto = math.min(s.auto + dt * Config.deliveryRate(s.levels), 5)
		local count = math.min(math.floor(s.auto), s.stock)
		if count > 0 then
			s.auto -= count
			s.stock -= count
			earn(s, count * Config.billValue(s.levels, s.rebirths))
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
		rollGold(s, count, Config.GOLD_CHANCE)
	end
	if s.stock ~= before then
		s.dirty = true
	end
	if s.raid then
		stepRaid(s, dt)
	elseif s.heat > 0 then
		local old = math.floor(s.heat)
		s.heat = math.max(0, s.heat - Config.HEAT_DECAY * dt * (if buffed(s, "donut") then 3 else 1))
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
	s.plot.model:SetAttribute("Running", s.stock < capacity and s.sheets > 0 and s.ink > 0 and not s.broken)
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
	plot.onMove = nil
	plot.paint, plot.rebirths = 1, 0
	World.setBroken(plot, false)
	plot.layout, plot.orders = {}, {}
	World.setPrinters(plot, 0)
	World.setTeam(plot, Config.newLevels())
	World.setParcels(plot, 0)
	plot.sign.Text = "GARAGE LIBRE"
	plot.info.Text = ""
	plot.handPrompt.Enabled = false
	plot.pcPrompt.Enabled = false
	World.setStock(plot, 0, Config.Capacity[1])
	World.setBase(plot, 0)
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

local function loadMissions(raw: any, levels: Config.Levels, rebirths: number): { Config.Mission }
	local missions = {}
	for i, kind in ipairs(Config.FirstMissions) do
		local m = type(raw) == "table" and raw[i]
		if type(m) == "table" and Config.Missions[m.kind] then
			local goal = math.max(1, number(m.goal, 1e300))
			missions[i] = { kind = m.kind, goal = goal, done = number(m.done, goal), reward = number(m.reward, 1e300) }
		else
			missions[i] = Config.newMission(kind, levels, rebirths)
		end
	end
	return missions
end

-- Cadeau du jour et argent gagné par le livreur pendant l'absence
local function welcomeBack(s: Session, seen: number)
	local today = os.time() // 86400
	local away = math.clamp(os.time() - seen, 0, Config.offlineMax(s.levels))
	local offline = 0
	if seen > 0 and away > 60 then
		offline = math.floor(away * Config.offlineRate(s.levels, s.rebirths))
	end
	local gift = 0
	if s.day == 0 then
		s.day, s.streak = today, 1 -- premier jour : le cadeau commence demain
	elseif today > s.day then
		s.streak = if today == s.day + 1 then s.streak + 1 else 1
		s.day = today
		gift = math.floor(Config.cargo(s.levels, s.rebirths) * math.min(s.streak, Config.DAILY_MAX) / 2) * (if s.levels.passVip > 0 then 2 else 1)
	end
	if offline + gift > 0 then
		earn(s, offline + gift)
		s.welcome = { offline = offline, gift = gift, streak = s.streak } :: any
	end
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
	setRiding(s, false)
	refreshBox(s)
	character:WaitForChild("Head", 5)
	World.dress(character, s.clothes)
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

-- Commandes non récupérées : elles attendent devant la base au retour
local function loadOrders(raw: any, levels: Config.Levels): { Order }
	local orders, used = {}, {}
	for _, o in ipairs(if type(raw) == "table" then raw else {}) do
		local id = type(o) == "table" and o.id
		if type(id) == "string" and not used[id] and (Config.Supplies[id] or id == "imprimantes" or Config.LineById[id]) then
			if Config.Supplies[id] or levels[id] < Config.maxLevel(id) then
				used[id] = true
				table.insert(orders, { id = id, ends = 0, quantity = number(o.quantity, 1e5), ready = false, carried = false })
			end
		end
	end
	return orders
end

local function loadLayout(raw: any, levels: Config.Levels): Config.Layout
	local layout: Config.Layout = {}
	local function try(id: string)
		local spot = type(raw) == "table" and raw[id]
		if type(spot) == "table" and type(spot[1]) == "number" and type(spot[2]) == "number" and type(spot[3]) == "number" then
			layout[id] = { math.round(spot[1]), math.round(spot[2]), math.round(spot[3] / 90) % 4 * 90 }
		end
	end
	for id in pairs(Config.Stations) do
		if id ~= "presse" then
			try(id)
		end
	end
	for i = 1, levels.imprimantes do
		try("imp" .. i)
	end
	return layout
end

local function loadReceipts(raw: any): { string }
	local list = {}
	for _, id in ipairs(if type(raw) == "table" then raw else {}) do
		if type(id) == "string" then
			table.insert(list, id)
		end
	end
	return list
end

local function loadCounts(raw: any, max: number): { [string]: number }
	local counts = {}
	for _, trophy in ipairs(Config.Trophies) do
		counts[trophy.kind] = number(type(raw) == "table" and raw[trophy.kind], max)
	end
	return counts
end

local function loadTills(raw: any, levels: Config.Levels, rebirths: number): { [string]: number }
	local tills = {}
	for _, f in ipairs(Config.Fronts) do
		tills[f.id] = number(type(raw) == "table" and raw[f.id], Config.frontRate(f, levels[f.id], rebirths) * Config.TILL_MINUTES)
	end
	return tills
end

local function loadClothes(raw: any): { [string]: number }
	local clothes = {}
	for _, shop in ipairs(Config.Shops) do
		for _, item in ipairs(shop.items) do
			local value = if item.wear and type(raw) == "table" then number(raw[item.id], 2) else 0
			if value > 0 then
				clothes[item.id] = value
			end
		end
	end
	return clothes
end

local function loadFound(raw: any): { number }
	local found = {}
	if type(raw) == "table" then
		for i = 1, #Config.Ingots do
			if table.find(raw, i) then
				table.insert(found, i)
			end
		end
	end
	return found
end

local function ownedPasses(userId: number): { [string]: boolean }
	local owned = {}
	for _, pass in ipairs(Config.Passes) do
		if pass.id > 0 then
			for try = 1, 3 do -- le service peut avoir un raté : on réessaie
				local ok, has = pcall(function()
					return MarketplaceService:UserOwnsGamePassAsync(userId, pass.id)
				end)
				if ok then
					owned[pass.key] = has or nil
					break
				end
				task.wait(try)
			end
		end
	end
	return owned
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
			levels[id] = number(d.levels[id], Config.maxLevel(id))
		end
		-- anciennes parties : donne au moins la base qui va avec le matériel
		for id, level in pairs(levels) do
			while Config.LineById[id] and level > Config.Bases[levels.base + 1].limit do
				levels.base += 1
			end
		end
	end
	local passes = ownedPasses(player.UserId)
	if not player.Parent then
		releasePlot(plot)
		return
	end
	for key in pairs(passes) do
		levels[key] = 1
	end
	local talents = {}
	for _, talent in ipairs(Config.Talents) do
		talents[talent.key] = number(type(d.talents) == "table" and d.talents[talent.key], Config.TALENT_MAX)
		levels[talent.key] = talents[talent.key]
	end
	local found = loadFound(d.found)
	levels.lingots = #found
	local capacity = Config.capacity(levels)
	local rebirths = number(d.rebirths, 1e6)
	local bag = number(d.bag, capacity)
	local s: Session = {
		player = player, plot = plot,
		cash = number(d.cash, 1e300), stock = number(d.stock, capacity), bag = bag, gold = number(d.gold, bag),
		heat = 0, rebirths = rebirths, levels = levels, total = number(d.total, 1e300),
		missions = loadMissions(d.missions, levels, rebirths),
		day = number(d.day, 1e9), streak = number(d.streak, 1e6), welcome = nil,
		offers = {}, deal = nil, nextOffer = workspace:GetServerTimeNow() + 20, offerId = 0,
		sheets = if d.sheets == nil then Config.START_SUPPLIES else number(d.sheets, 1e6),
		ink = if d.ink == nil then Config.START_SUPPLIES else number(d.ink, 1e6),
		orders = loadOrders(d.orders, levels), layout = loadLayout(d.layout, levels), passes = passes,
		tired = table.create(#Config.Buyers, 0), tiredAt = os.clock(), wanted = number(d.wanted, Config.WANTED_MAX), wantedAt = os.clock(),
		broken = false, wear = 0, breakAt = math.random(Config.BREAK_MIN, Config.BREAK_MAX),
		talents = talents, paint = math.max(1, number(d.paint, #Config.Paints)), paintAt = 0,
		stats = loadCounts(d.stats, 1e12), trophies = loadCounts(d.trophies, #Config.TrophyRewards), codes = loadReceipts(d.codes), codeAt = 0,
		play = number(d.play, 86400), playDay = number(d.playDay, 1e9), gifts = number(d.gifts, #Config.Gifts), riding = nil, found = found, race = nil, raceAt = number(d.raceAt, 1e12), raceBest = number(d.raceBest, 1e5), tills = loadTills(d.tills, levels, rebirths),
		buffs = {}, clothes = loadClothes(d.clothes), crowd = 0, fame = number(d.fame, 100), throwAt = 0, banned = {}, check = nil,
		wageAt = os.clock(), receipts = loadReceipts(d.receipts), box = nil,
		printed = 0, auto = 0, lastHand = 0, lastSave = os.clock(), raid = nil,
		dirty = true, canSave = ok, tutorial = number(d.tutorial, 3),
		cashStat = cashStat, rebirthStat = rebirthStat,
	}
	welcomeBack(s, number(d.seen, 1e12))
	plot.model:SetAttribute("Owner", player.UserId)
	plot.handPrompt.Enabled = true
	plot.pcPrompt.Enabled = true
	applyLevels(s)
	refreshPlot(s)
	plot.onMove = function(who, id)
		if who == player then
			notice(s, "move", id)
		end
	end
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
		s.cash -= math.floor(s.cash * raidFine(s))
		s.bag, s.gold = 0, 0
		s.raid.car:Destroy()
		s.raid = nil
	end
	dismissFixer(s)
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
			if not s then
				return
			end
			local parcel = findOrder(s, id)
			if parcel and parcel.carried then
				install(s, parcel)
			else
				buy(s, id)
			end
		end)
	end
	plot.repairPrompt.Triggered:Connect(function(player)
		local s = owner(player)
		if s then
			callFixer(s)
		end
	end)
	plot.parcelPrompt.Triggered:Connect(function(player)
		local s = owner(player)
		if s then
			collect(s)
		end
	end)
	plot.basePrompt.Triggered:Connect(function(player)
		local s = owner(player)
		if s then
			buy(s, "base")
		end
	end)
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
		rollGold(s, 1, Config.GOLD_HAND_CHANCE)
		progress(s, "dessiner", 1)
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
for i, p in ipairs(World.shops) do
	p.Triggered:Connect(function(player)
		local s = sessions[player]
		if s and not s.check and not s.raid and near(player, Config.Shops[i].pos, Config.SHOP_RANGE) then
			notice(s, "magasin", "", i)
		end
	end)
end
assert(World.fountain).Triggered:Connect(function(player)
	local s = sessions[player]
	if s and near(player, Vector3.zero, 30) then
		throwBills(s)
	end
end)
for id, p in pairs(World.fronts) do
	p.Triggered:Connect(function(player)
		local s = sessions[player]
		if s and near(player, (p.Parent :: BasePart).CFrame.Position, 18) then
			openTill(s, id)
		end
	end)
end
assert(World.race).Triggered:Connect(function(player)
	local s = sessions[player]
	if s and near(player, gates[1], 45) then
		startRace(s)
	end
end)
airport.prompt.Triggered:Connect(function(player)
	local s = sessions[player]
	if s then
		rebirth(s)
	end
end)
for i, dealer in ipairs(dealers) do
	dealer.prompt.Triggered:Connect(function(player)
		local s = sessions[player]
		if s then
			deliver(s, i)
		end
	end)
end
PhoneEvent.OnServerEvent:Connect(function(player, action, id)
	local s = sessions[player]
	if s and type(action) == "string" then
		phone(s, action, id)
	end
end)
BuyEvent.OnServerEvent:Connect(function(player, id)
	local s = sessions[player]
	if s and type(id) == "string" then
		if string.sub(id, 1, 6) == "achat:" then
			shopBuy(s, string.sub(id, 7))
		elseif string.sub(id, 1, 10) == "distraire:" then
			distractClerk(s, tonumber(string.sub(id, 11)))
		else
			buy(s, id)
		end
	end
end)
PlaceEvent.OnServerEvent:Connect(function(player, id, x, z, turn)
	local s = sessions[player]
	if not s or type(id) ~= "string" then
		return
	end
	for _, n in ipairs({ x, z, turn }) do
		if type(n) ~= "number" or n ~= n or math.abs(n) > 1000 then
			return
		end
	end
	if type(x) == "number" and type(z) == "number" and type(turn) == "number" then
		place(s, id, x, z, turn)
	end
end)

-- Achats en Robux
MarketplaceService.PromptGamePassPurchaseFinished:Connect(function(player, passId, bought)
	local s = sessions[player]
	if not s or not bought then
		return
	end
	for _, pass in ipairs(Config.Passes) do
		if pass.id > 0 and pass.id == passId then
			s.passes[pass.key] = true
			applyPasses(s)
			notice(s, "buy", `{pass.icon} {pass.name} activé, merci !`)
		end
	end
end)
MarketplaceService.ProcessReceipt = function(receipt)
	local again = Enum.ProductPurchaseDecision.NotProcessedYet
	local player = Players:GetPlayerByUserId(receipt.PlayerId)
	local s = player and sessions[player]
	if not s or not s.canSave then
		return again -- Roblox redemandera plus tard
	end
	local id = tostring(receipt.PurchaseId)
	if not table.find(s.receipts, id) then
		local product
		for _, p in ipairs(Config.Products) do
			if p.id > 0 and p.id == receipt.ProductId then
				product = p
			end
		end
		if not product then
			return again
		end
		table.insert(s.receipts, id)
		if #s.receipts > 50 then
			table.remove(s.receipts, 1)
		end
		grantProduct(s, product)
	end
	-- validé seulement une fois l'argent vraiment sauvegardé
	return if save(s) then Enum.ProductPurchaseDecision.PurchaseGranted else again
end

ReadyEvent.OnServerEvent:Connect(function(player)
	-- l'interface peut être prête avant la fin du chargement
	local limit = os.clock() + 30
	while not sessions[player] and player.Parent and os.clock() < limit do
		task.wait(0.2)
	end
	local s = sessions[player]
	if s then
		s.dirty = true
		if s.welcome then
			notice(s, "welcome", "", s.welcome)
			s.welcome = nil
		end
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

-- Heure de pointe : un client au hasard, accessible au moins au joueur le plus avancé
local function setRush(index: number?)
	if rush then
		World.setRush(buyers[rush], Config.Buyers[rush], false)
	end
	rush = index
	if index then
		World.setRush(buyers[index], Config.Buyers[index], true)
	end
	for _, s in pairs(sessions) do
		s.dirty = true
		if index then
			notice(s, "rush", `🔥 {Config.Buyers[index].name} paie double pendant {Config.RUSH_TIME} s !`)
		end
	end
end
task.spawn(function()
	while true do
		task.wait(Config.RUSH_EVERY - Config.RUSH_TIME)
		local best = 1
		for _, s in pairs(sessions) do
			for i, buyer in ipairs(Config.Buyers) do
				if Config.realism(s.levels) >= buyer.min then
					best = math.max(best, i)
				end
			end
		end
		setRush(math.random(best))
		task.wait(Config.RUSH_TIME)
		setRush(nil)
	end
end)

-- Mallettes perdues : la première personne à la toucher la garde
task.spawn(function()
	while true do
		task.wait(Config.LOOT_EVERY - Config.LOOT_TIME)
		local position = Config.LootSpots[math.random(#Config.LootSpots)]
		local model = World.loot(position)
		for _, s in pairs(sessions) do
			notice(s, "parcel", "💼 Une mallette est tombée ! Suis le rayon doré")
		end
		local limit = os.clock() + Config.LOOT_TIME
		local winner: Session? = nil
		while not winner and os.clock() < limit do
			task.wait(0.2)
			for _, s in pairs(sessions) do
				if not winner and not s.raid and near(s.player, position, 7) then
					winner = s
				end
			end
		end
		model:Destroy()
		if winner then
			local reward = Config.cargo(winner.levels, winner.rebirths)
			earn(winner, reward)
			notice(winner, "sell", `+{Config.money(reward)}`)
			for _, s in pairs(sessions) do
				if s ~= winner then
					notice(s, "parcel", `💼 {winner.player.DisplayName} a trouvé la mallette`)
				end
			end
		end
	end
end)

-- Tableau des plus riches
local names: { [string]: string } = {}
task.spawn(function()
	while true do
		local page = Data.top()
		local lines = { "🏆 LES PLUS RICHES 🏆", "" }
		for i, entry in ipairs(page or {}) do
			if not names[entry.key] then
				local ok, name = pcall(function()
					return Players:GetNameFromUserIdAsync(tonumber(entry.key) :: number)
				end)
				if ok then
					names[entry.key] = name
				end
			end
			table.insert(lines, `{i}. {names[entry.key] or "???"} - {Config.money(entry.value)}`)
		end
		if #lines == 2 then
			table.insert(lines, "Personne pour l'instant...")
		end
		if World.top then
			World.top.Text = table.concat(lines, "\n")
		end
		task.wait(120)
	end
end)

local startedAt = os.clock() - 60 -- commence en début de matinée
local timeAt = 0
while true do
	local dt = math.min(task.wait(TICK), 1)
	local dark = night
	if os.clock() - timeAt >= 0.5 then -- deux fois par seconde suffit
		timeAt = os.clock()
		dark = World.setTime(timeAt - startedAt)
		World.showChecks(workspace:GetServerTimeNow())
	end
	if dark ~= night then
		night = dark
		for _, s in pairs(sessions) do
			s.dirty = true
			notice(s, "rush", if dark then "🌙 La nuit tombe : la police est moins attentive" else "☀️ Le jour se lève")
		end
	end
	for _, s in pairs(sessions) do
		step(s, dt)
		flush(s)
		if s.canSave and os.clock() - s.lastSave > AUTOSAVE then
			s.lastSave = os.clock()
			task.spawn(save, s)
		end
	end
end
