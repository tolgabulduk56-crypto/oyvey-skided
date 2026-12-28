-- Joue une partie complète dans un faux Roblox (temps simulé). Usage : lune run tools/test
local fs = require("@lune/fs")
local luau = require("@lune/luau")
local roblox = require("@lune/roblox")
local serde = require("@lune/serde")
local process = require("@lune/process")
local Instance, Vector3, CFrame = roblox.Instance, roblox.Vector3, roblox.CFrame

-- Temps simulé -----------------------------------------------------------
local now, queue = 0, {}
local function resume(co, ...)
	local ok, err = coroutine.resume(co, ...)
	if not ok then
		error(debug.traceback(co, tostring(err)), 0)
	end
end
local function after(t, co, ...)
	table.insert(queue, { at = now + t, co = co, args = { ... } })
end
local task = {
	spawn = function(f, ...)
		local co = if type(f) == "thread" then f else coroutine.create(f)
		resume(co, ...)
		return co
	end,
	delay = function(t, f, ...)
		after(t, coroutine.create(f), ...)
	end,
	wait = function(t)
		local start = now
		after(math.max(t or 0, 1 / 60), coroutine.running())
		coroutine.yield()
		return now - start
	end,
}
local function run(seconds)
	local limit = now + seconds
	while true do
		local best
		for i, job in queue do
			if job.at <= limit and (not best or job.at < queue[best].at) then
				best = i
			end
		end
		if not best then
			break
		end
		local job = table.remove(queue, best)
		now = math.max(now, job.at)
		resume(job.co, table.unpack(job.args))
	end
	now = limit
end

-- Signaux et méthodes absents de Lune --------------------------------------
local signals = {}
local function signal(inst, name)
	signals[inst] = signals[inst] or {}
	local s = signals[inst][name]
	if not s then
		s = { list = {} }
		function s:Connect(f)
			table.insert(self.list, f)
			return { Disconnect = function() end }
		end
		function s:Fire(...)
			for _, f in table.clone(self.list) do
				task.spawn(f, ...)
			end
		end
		signals[inst][name] = s
	end
	return s
end
local function event(class, name)
	roblox.implementProperty(class, name, function(i)
		return signal(i, name)
	end)
end
event("ProximityPrompt", "Triggered")
event("RemoteEvent", "OnServerEvent")
event("RemoteEvent", "OnClientEvent")
event("Players", "PlayerAdded")
event("Players", "PlayerRemoving")
event("Player", "CharacterAdded")
event("Humanoid", "Died")
event("GuiButton", "Activated")
event("UserInputService", "InputBegan")
event("RunService", "RenderStepped")
event("Instance", "ChildAdded")
roblox.implementMethod("Instance", "GetPropertyChangedSignal", function(i, p)
	return signal(i, "changed_" .. p)
end)
roblox.implementMethod("Instance", "WaitForChild", function(i, n)
	return assert(i:FindFirstChild(n), "WaitForChild sans fin : " .. n)
end)
roblox.implementMethod("Players", "GetPlayers", function(i)
	return i:GetChildren()
end)
local kicked = 0
roblox.implementMethod("Player", "Kick", function()
	kicked += 1
end)
roblox.implementMethod("Workspace", "GetServerTimeNow", function()
	return now
end)
roblox.implementMethod("Sound", "Play", function() end)
roblox.implementMethod("TweenService", "Create", function(_, o, _info, goal)
	return {
		Play = function()
			for k, v in goal do
				o[k] = v
			end
		end,
	}
end)
local SCREEN = roblox.Vector2.new(tonumber(process.env.W) or 1280, tonumber(process.env.H) or 720)
local fakeInstance = {
	new = function(class)
		local i = Instance.new(class)
		if class == "ScreenGui" then
			i.AbsoluteSize = SCREEN
		end
		return i
	end,
}
roblox.implementMethod("Model", "PivotTo", function(m, cf)
	local root = m.PrimaryPart or m:FindFirstChild("HumanoidRootPart")
	local delta = cf * root.CFrame:Inverse()
	for _, d in m:GetDescendants() do
		if d:IsA("BasePart") then
			d.CFrame = delta * d.CFrame
		end
	end
end)
roblox.implementMethod("ParticleEmitter", "Emit", function() end)
local toServer, toClient, seen = {}, {}, {}
local me
roblox.implementMethod("RemoteEvent", "FireServer", function(r, ...)
	table.insert(toServer, r.Name)
	signal(r, "OnServerEvent"):Fire(me, ...)
end)
roblox.implementMethod("RemoteEvent", "FireClient", function(r, player, ...)
	if player == me then
		toClient[r.Name] = { ... }
		if r.Name == "Notice" then
			seen[(...)] = { ... }
		end
		signal(r, "OnClientEvent"):Fire(...)
	end
end)

-- Faux DataStore
local disk, storeDown = {}, false
local store = {
	GetAsync = function(_, k)
		assert(not storeDown, "DataStore en panne")
		task.wait(0.2)
		return if disk[k] then serde.decode("json", disk[k]) else nil
	end,
	SetAsync = function(_, k, v)
		assert(not storeDown, "DataStore en panne")
		task.wait(0.2)
		disk[k] = serde.encode("json", v)
	end,
}

-- Charge le vrai fichier de jeu --------------------------------------------
local place = roblox.deserializePlace(fs.readFile("FauxBillets.rbxl"))
local workspace = place:GetService("Workspace")
local closers = {}
roblox.implementMethod("DataModel", "BindToClose", function(_, f)
	table.insert(closers, f)
end)
roblox.implementMethod("DataStoreService", "GetDataStore", function()
	return store
end)
local ranks = {}
roblox.implementMethod("DataStoreService", "GetOrderedDataStore", function()
	return {
		SetAsync = function(_, k, v)
			assert(v == math.floor(v), "le classement veut des entiers")
			ranks[k] = v
		end,
		GetSortedAsync = function()
			local page = {}
			for k, v in ranks do
				table.insert(page, { key = k, value = v })
			end
			table.sort(page, function(a, b) return a.value > b.value end)
			return { GetCurrentPage = function() return page end }
		end,
	}
end)
roblox.implementMethod("Players", "GetNameFromUserIdAsync", function(_, id)
	return "Joueur" .. id
end)
local Players = place:GetService("Players")
local cam = Instance.new("Camera")
cam.Parent = workspace
workspace.CurrentCamera = cam

local cache = {}
local env
local function load(script)
	local e = table.clone(env)
	e.script = script
	return luau.load(script.Source, { debugName = script.Name, environment = e, injectGlobals = true })
end
env = {
	game = place, workspace = workspace, task = task, Instance = fakeInstance, Enum = roblox.Enum,
	os = { clock = function() return now end, time = function() return 1800000000 + math.floor(now) end },
	warn = function() end,
	require = function(m)
		if not cache[m] then
			cache[m] = { load(m)() }
		end
		return cache[m][1]
	end,
	-- absent de Lune
	TweenInfo = { new = function() return {} end },
}
for _, k in { "Vector3", "Vector2", "CFrame", "Color3", "UDim", "UDim2", "ColorSequence", "ColorSequenceKeypoint", "NumberSequence", "NumberRange" } do
	env[k] = roblox[k]
end

local Config = env.require(place:GetService("ReplicatedStorage").Shared.Config)
local goldChance = Config.GOLD_CHANCE
Config.GOLD_CHANCE = 0 -- hasard coupé pour les vérifications exactes
task.spawn(load(place:GetService("ServerScriptService").Main))
local map = workspace.Entrepots

local function join(id)
	local p = Instance.new("Player")
	p.Name = "Joueur" .. id
	p.DisplayName = p.Name
	p.UserId = id
	Instance.new("PlayerGui").Parent = p
	local c = Instance.new("Model")
	c.Name = p.Name
	Instance.new("Humanoid").Parent = c
	local hrp = Instance.new("Part")
	hrp.Name = "HumanoidRootPart"
	hrp.Parent = c
	c.Parent = workspace
	p.Character = c
	p.Parent = Players
	signal(Players, "PlayerAdded"):Fire(p)
	return p
end
local function leave(p)
	signal(Players, "PlayerRemoving"):Fire(p)
	p.Parent = nil
end
local function plotOf(p)
	for _, m in map:GetChildren() do
		if m:GetAttribute("Owner") == p.UserId then
			return m
		end
	end
end
local function go(p, v)
	p.Character.HumanoidRootPart.CFrame = CFrame.new(v + Vector3.new(0, 3, 0))
end
local function at(p, x, z)
	return (plotOf(p):GetAttribute("CF") * CFrame.new(x, 0, z)).Position
end
local function state()
	return toClient.State[1]
end
local function buyerPrompt(i)
	return workspace.Carte["Client_" .. Config.Buyers[i].id].Head.ProximityPrompt
end
local function sellAt(p, i)
	go(p, (Config.facing(Config.BuyerSpots[i]) * CFrame.new(0, 0, -5)).Position)
	signal(buyerPrompt(i), "Triggered"):Fire(p)
	run(0.3)
end
local function check(ok, name)
	print((if ok then "ok    " else "ÉCHEC ") .. name)
	if not ok then
		process.exit(1)
	end
end

-- Export pour l'aperçu visuel
local function dump(inst)
	local o = { class = inst.ClassName, name = inst.Name, kids = {} }
	for _, k in { "Position", "Size", "AnchorPoint", "BackgroundColor3", "BackgroundTransparency", "Visible", "ZIndex", "Text", "TextSize", "TextColor3", "TextTransparency", "Font", "TextXAlignment", "Rotation", "CornerRadius", "Color", "Thickness", "Transparency", "Scale", "CellSize", "CellPadding", "AutomaticSize", "LayoutOrder", "Shape", "CFrame", "Material", "ClipsDescendants", "TextStrokeTransparency" } do
		local ok, v = pcall(function() return (inst :: any)[k] end)
		if ok and v ~= nil then
			local t = roblox and typeof(v)
			if t == "UDim2" then
				o[k] = { v.X.Scale, v.X.Offset, v.Y.Scale, v.Y.Offset }
			elseif t == "UDim" then
				o[k] = { v.Scale, v.Offset }
			elseif t == "Vector2" then
				o[k] = { v.X, v.Y }
			elseif t == "Vector3" then
				o[k] = { v.X, v.Y, v.Z }
			elseif t == "Color3" then
				o[k] = { math.round(v.R * 255), math.round(v.G * 255), math.round(v.B * 255) }
			elseif t == "CFrame" then
				o[k] = { v:GetComponents() }
			elseif t == "ColorSequence" then
				o[k] = {}
				for i, key in v.Keypoints do
					o[k][i] = { key.Time, math.round(key.Value.R * 255), math.round(key.Value.G * 255), math.round(key.Value.B * 255) }
				end
			elseif t == "EnumItem" then
				o[k] = v.Name
			elseif type(v) ~= "userdata" then
				o[k] = v
			end
		end
	end
	for _, c in inst:GetChildren() do
		table.insert(o.kids, dump(c))
	end
	return o
end
local out = process.env.APERCU
local function snap(name, what)
	if out then
		fs.writeFile(out .. "/" .. name .. ".json", serde.encode("json", dump(what)))
	end
end

-- Scénario -------------------------------------------------------------------
me = join(1)
Players.LocalPlayer = me
run(2)
check(plotOf(me) ~= nil, "un entrepôt est attribué")
task.spawn(load(place:GetService("StarterPlayer").StarterPlayerScripts.Main))
local function client(seconds)
	for _ = 1, seconds * 10 do
		run(0.1)
		signal(place:GetService("RunService"), "RenderStepped"):Fire(0.1)
	end
end
client(4)
check(state() ~= nil and state().stock >= 2, "la production tourne")
local gui = me.PlayerGui.Jeu
snap("hud_debut", gui)
check(plotOf(me).presse.Anchor.ProximityPrompt.Enabled, "les boutons du propriétaire sont actifs")

client(40)
check(state().stock == 20, "la caisse s'arrête à sa capacité")
go(me, at(me, 0, -16))
client(1)
check(state().bag == 20, "marcher près de la caisse la ramasse")
sellAt(me, 2)
check(state().cash == 0 and state().bag == 20, "l'épicier refuse les gribouillis")
signal(buyerPrompt(1), "Triggered"):Fire(me)
check(state().bag == 20, "vendre de trop loin est refusé")
sellAt(me, 1)
check(state().cash == 100 and state().bag == 0, "Kévin achète 20 billets pour 100 $")
local buyEvent = place:GetService("ReplicatedStorage").Remotes.Buy
buyEvent:FireServer("papier")
run(0.3)
check(state().cash == 60 and state().levels.papier == 1, "acheter du papier")
for _, bad in { "nimporte", 12, {}, "gravure" } do
	buyEvent:FireServer(bad)
end
run(0.3)
check(state().cash == 60, "achats invalides ou trop chers refusés")

-- Un autre joueur ne peut rien faire chez moi
local other = join(2)
run(1)
signal(plotOf(me).papier.Anchor.ProximityPrompt, "Triggered"):Fire(other)
run(0.3)
check(state().levels.papier == 1, "un voisin ne peut pas utiliser mes machines")
leave(other)
run(1)

-- Le garage bloque le matériel au niveau 2
check(Config.blockedBy("papier", 2, 0) == "Maison" and Config.blockedBy("papier", 1, 0) == nil, "la base limite le matériel")
buyEvent:FireServer("base")
run(0.3)
check(state().levels.base == 0, "pas de maison sans argent")

-- Missions, billets en or, heure de pointe
local hand
for _, d in plotOf(me):GetDescendants() do
	if d.ClassName == "ProximityPrompt" and d.ActionText == "Dessiner un billet" then
		hand = d
	end
end
go(me, at(me, -13, 12))
Config.GOLD_HAND_CHANCE = 0
local cashBefore = state().cash
for _ = 1, 15 do
	signal(hand, "Triggered"):Fire(me)
	run(0.4)
end
check(state().cash > cashBefore and seen.mission ~= nil, "une mission finie paie et est remplacée")
check(#state().missions == 3 and state().missions[2].kind ~= "dessiner", "la nouvelle mission est différente")
Config.GOLD_CHANCE = 1
go(me, at(me, 0, -16))
run(1)
check(state().gold > 0 and seen.gold ~= nil, "les billets en or tombent")
local s0 = state()
local expected = (s0.bag + s0.gold * 9) * Config.billValue(s0.levels, 0)
sellAt(me, 1)
check(state().cash - s0.cash >= expected and state().gold == 0, "un billet en or vaut 10 billets")
Config.GOLD_CHANCE = goldChance
while not state().rush do
	run(1)
end
local r = state().rush
check(workspace.Carte["Client_" .. Config.Buyers[r].id].Beacon.Transparency < 1, "l'heure de pointe s'affiche")
run(5)
go(me, at(me, 0, -16))
run(1)
local snapState = state()
sellAt(me, r)
check(state().cash - snapState.cash >= snapState.bag * Config.billValue(snapState.levels, 0) * 2, "l'heure de pointe paie double")
while state().rush do
	run(1)
end
check(workspace.Carte["Client_" .. Config.Buyers[r].id].Beacon.Transparency == 1, "l'heure de pointe se termine")

-- Téléphone : offre, négociation, livraison, piège
local phoneEvent = place:GetService("ReplicatedStorage").Remotes.Phone
local function waitOffer()
	while #state().offers == 0 do
		run(1)
	end
	return state().offers[1]
end
local function fillBag(count)
	go(me, at(me, 0, -16))
	while state().bag < count do
		run(1)
	end
end
local function meet(spot)
	go(me, (Config.dealFrame(spot) * CFrame.new(0, 0, -4)).Position)
	signal(workspace.Carte["Rendezvous" .. spot].Head.ProximityPrompt, "Triggered"):Fire(me)
	run(0.3)
end
local traps = {}
for i, t in Config.Trust do
	traps[i] = t.trap
	t.trap = 0
end
local offer = waitOffer()
Config.HAGGLE_CHANCE = 1
local askedPrice = offer.price
phoneEvent:FireServer("negocier", offer.id)
run(0.3)
check(state().offers[1].price == math.floor(askedPrice * Config.HAGGLE_BONUS), "négocier augmente le prix")
phoneEvent:FireServer("negocier", offer.id)
run(0.3)
check(state().offers[1].price == math.floor(askedPrice * Config.HAGGLE_BONUS), "on ne négocie qu'une fois")
for _, bad in { "accepter", "nimporte" } do
	phoneEvent:FireServer(bad, 99999)
end
phoneEvent:FireServer(12, {})
run(0.3)
check(state().deal == nil, "offres inventées refusées")
client(0.3)
signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.T }, false)
run(80)
client(0.3)
snap("hud_telephone", gui)
signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.T }, false)
offer = waitOffer()
phoneEvent:FireServer("accepter", offer.id)
run(0.3)
check(state().deal ~= nil and #state().offers == 0, "accepter une offre ouvre un contrat")
fillBag(offer.count)
client(0.3)
meet(offer.spot % #Config.DealSpots + 1)
check(state().deal ~= nil, "mauvais point de rendez-vous refusé")
local before = state()
meet(offer.spot)
check(state().deal == nil and state().cash >= before.cash + offer.price and state().bag == before.bag - offer.count, "la livraison est payée")
offer = waitOffer()
phoneEvent:FireServer("accepter", offer.id)
run(Config.DEAL_TIME + 1)
check(state().deal == nil, "un contrat trop lent est perdu")
for _, t in Config.Trust do
	t.trap = 1
end
offer = waitOffer()
phoneEvent:FireServer("accepter", offer.id)
run(0.3)
fillBag(offer.count)
meet(offer.spot)
check(state().raid ~= nil, "un piège fait venir la police")
go(me, at(me, 0, 0))
run(0.5)
for i, t in Config.Trust do
	t.trap = traps[i]
end

-- Joueur « normal » jusqu'à 100 % de réalisme : mesure la durée de la partie
local start, trips, raids = now, 0, 0
local milestones, seenTier = {}, 1
local function buyAll()
	while true do
		local best, bestCost
		for _, line in Config.Lines do
			local c = Config.cost(line.id, state().levels[line.id])
			if c and not Config.blockedBy(line.id, state().levels[line.id], state().levels.base) and (not bestCost or c < bestCost) then
				best, bestCost = line.id, c
			end
		end
		local nextBase = Config.cost("base", state().levels.base)
		if nextBase and nextBase <= state().cash then
			best, bestCost = "base", nextBase
			table.insert(milestones, `[{Config.Bases[state().levels.base + 2].name} {math.round((now - start) / 60)} min]`)
		end
		if not best or bestCost > state().cash then
			return
		end
		buyEvent:FireServer(best)
		run(0.2)
	end
end
while Config.realism(state().levels) < 100 and now - start < 6 * 3600 do
	go(me, at(me, 0, -16))
	run(0.5)
	buyAll()
	local wait = 0
	while state().bag < Config.capacity(state().levels) * 0.8 and wait < 90 do
		run(1)
		wait += 1
	end
	run(9) -- trajet
	local realism, pick = Config.realism(state().levels), 1
	for i, b in Config.Buyers do
		if realism >= b.min then
			pick = i
		end
	end
	while state().heat + Config.heatGain(Config.Buyers[pick], state().levels, state().bag) >= 100 do
		run(1)
	end
	sellAt(me, pick)
	trips += 1
	if state().raid then
		raids += 1
	end
	run(9)
	local tier = Config.tier(Config.realism(state().levels))
	if tier ~= seenTier then
		seenTier = tier
		table.insert(milestones, `{tier}: {math.round((now - start) / 60)} min`)
	end
end
print("      paliers : " .. table.concat(milestones, ", "))
print(`      100 % atteint en {math.round((now - start) / 60)} min, {trips} ventes`)
check(state().levels.base == 3, "toutes les bases sont achetables")
check(Config.realism(state().levels) == 100, "le 100 % est atteignable")

-- Police : attrapé puis échappé
local function force()
	-- vend sac après sac sans attendre, avec l'avocat au niveau actuel
	for _ = 1, 60 do
		go(me, at(me, 0, -16))
		run(6)
		sellAt(me, 5)
		if state().raid then
			return true
		end
	end
	return false
end
local gotRaid = force()
print("      descente avec avocat " .. state().levels.avocat .. " : " .. tostring(gotRaid))
check(gotRaid, "trop vendre fait venir la police")
if gotRaid then
	client(1)
	snap("hud_police", gui)
	local cash = state().cash
	run(8)
	check(state().raid == nil and state().cash < cash + 1 and toClient.Notice[1] == "caught", "immobile : attrapé, amende")
	assert(force())
	-- fuite à pied par les rues, depuis la banque jusqu'à ma base, de l'autre côté de l'avenue
	local home = plotOf(me):GetAttribute("CF").Position
	local side = math.sign(home.Z)
	local street = Config.streetBetween(Config.BuyerSpots[5].X, home.X)
	local pos = me.Character.HumanoidRootPart.CFrame.Position
	for _, w in { Vector3.new(street, 0, pos.Z), Vector3.new(street, 0, side * 90), Vector3.new(home.X, 0, side * 90), home } do
		while (w - pos * Vector3.new(1, 0, 1)).Magnitude > 1 and state().raid do
			local d = w - pos * Vector3.new(1, 0, 1)
			pos += d.Unit * math.min(2, d.Magnitude)
			go(me, pos * Vector3.new(1, 0, 1))
			run(0.1)
		end
	end
	run(0.5)
	check(state().raid == nil and seen.escaped ~= nil, "courir à 20 studs/s par les rues permet de semer la police")
end
go(me, at(me, 0, -16))
client(3)
check(state().cash > 0, "l'argent rentre")
if out then
	signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.F }, false)
	client(0.2)
	snap("hud_atelier", gui)
	signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.F }, false)
	local belt = Instance.new("Folder")
	local BillArt = env.require(place:GetService("ReplicatedStorage").Shared.BillArt)
	for i = 1, 8 do
		local f = Instance.new("Frame")
		f.Name = "Palier" .. i
		BillArt.draw(f, i, 200)
		f.Parent = belt
	end
	snap("billets", belt)
	for _, f in belt:GetChildren() do
		BillArt.setUV(f.Bill, true)
	end
	snap("billets_uv", belt)
	-- une base de chaque niveau pour l'image
	local World = env.require(place:GetService("ServerScriptService").World)
	local copies = Instance.new("Folder")
	for i = 1, 4 do
		local p = World.makePlot(copies, i)
		World.setBase(p, i - 1)
		for _, line in Config.Lines do
			World.setGear(p, line.id, Config.Bases[i].limit)
		end
	end
	snap("bases", copies)
	snap("monde", workspace)
end

-- Sauvegarde, départ, retour
local saved = state()
leave(me)
run(3)
check(plotOf(me) == nil, "l'entrepôt est libéré au départ")
me = join(1)
run(2)
check(state().cash >= saved.cash * 0.99 and state().levels.presse == 5, "la partie est restaurée")
local kiosk
for _, d in workspace.Carte.Aeroport:GetDescendants() do
	if d.ClassName == "ProximityPrompt" then
		kiosk = d
	end
end
go(me, kiosk.Parent.CFrame.Position)
signal(kiosk, "Triggered"):Fire(me)
run(0.5)
check(state().rebirths == 1 and state().cash < 100 and state().levels.presse == 0, "nouvelle identité")
client(1)
snap("hud_identite", gui)

-- Retour le lendemain : cadeau et gains du livreur
state().levels.livreur = 5
leave(me)
run(86400)
seen = {}
me = join(1)
Players.LocalPlayer = me
run(1)
place:GetService("ReplicatedStorage").Remotes.Ready:FireServer()
run(1)
check(seen.welcome and seen.welcome[3].gift > 0 and seen.welcome[3].offline > 0, "cadeau du jour et gains pendant l'absence")
check(seen.welcome[3].streak == 2, "les jours de suite sont comptés")
run(130)
check(string.find(workspace.Carte:FindFirstChild("Top", true).Text, "Joueur1") ~= nil, "le classement affiche les plus riches")

-- Panne du DataStore : ne doit rien écraser
leave(me)
run(3)
local keep = disk["joueur_1"]
storeDown = true
me = join(1)
run(10)
check(state().saving == false, "panne détectée")
storeDown = false
leave(me)
run(3)
check(disk["joueur_1"] == keep, "une panne n'écrase pas la sauvegarde")

-- Serveur plein et fermeture
local crowd = {}
for i = 10, 16 do
	table.insert(crowd, join(i))
end
run(2)
check(kicked == 1, "le 7e joueur est refusé proprement")
task.spawn(closers[1])
run(3)
check(disk["joueur_12"] ~= nil, "sauvegarde à la fermeture du serveur")
print("Tout est bon.")
