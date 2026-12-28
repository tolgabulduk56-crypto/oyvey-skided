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
for _, name in { "MouseEnter", "MouseLeave", "MouseButton1Down", "MouseButton1Up" } do
	event("GuiButton", name)
end
event("RunService", "RenderStepped")
event("Instance", "ChildAdded")
event("Instance", "DescendantAdded")
event("MarketplaceService", "PromptGamePassPurchaseFinished")
local receiptHandler
roblox.implementProperty("MarketplaceService", "ProcessReceipt", function()
	return receiptHandler
end, function(_, f)
	receiptHandler = f
end)
local inStudio = false
roblox.implementMethod("RunService", "IsStudio", function()
	return inStudio
end)
local ownedPass = {}
roblox.implementMethod("MarketplaceService", "UserOwnsGamePassAsync", function(_, _, id)
	return ownedPass[id] == true
end)
roblox.implementMethod("MarketplaceService", "GetProductInfo", function()
	return { PriceInRobux = 99 }
end)
roblox.implementMethod("Instance", "GetPropertyChangedSignal", function(i, p)
	return signal(i, "changed_" .. p)
end)
roblox.implementMethod("Instance", "WaitForChild", function(i, n)
	return assert(i:FindFirstChild(n), "WaitForChild sans fin : " .. n)
end)
roblox.implementMethod("Players", "GetPlayerByUserId", function(i, id)
	for _, p in i:GetChildren() do
		if p.UserId == id then
			return p
		end
	end
	return nil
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
	local pivot = m.PrimaryPart or m:FindFirstChild("HumanoidRootPart") or m:FindFirstChildWhichIsA("BasePart")
	local move = cf * pivot.CFrame:Inverse()
	for _, d in m:GetDescendants() do
		if d:IsA("BasePart") then
			d.CFrame = move * d.CFrame
		end
	end
end)
roblox.implementMethod("Model", "GetPivot", function(m)
	local first = m.PrimaryPart or m:FindFirstChildWhichIsA("BasePart")
	return if first then first.CFrame else roblox.CFrame.new()
end)
roblox.implementMethod("ParticleEmitter", "Emit", function() end)
local toServer, toClient, seen = {}, {}, {}
local me
roblox.implementMethod("RemoteEvent", "FireServer", function(r, ...)
	table.insert(toServer, r.Name)
	signal(r, "OnServerEvent"):Fire(me, ...)
end)
roblox.implementMethod("RemoteEvent", "FireAllClients", function(r, ...)
	signal(r, "OnClientEvent"):Fire(...)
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
place:GetService("UserInputService").KeyboardEnabled = true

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
for _, k in { "Vector3", "Vector2", "CFrame", "Color3", "UDim", "UDim2", "ColorSequence", "ColorSequenceKeypoint", "NumberSequence", "NumberRange", "Region3" } do
	env[k] = roblox[k]
end

local Config = env.require(place:GetService("ReplicatedStorage").Shared.Config)
local goldChance = Config.GOLD_CHANCE
Config.GOLD_CHANCE = 0 -- hasard coupé pour les vérifications exactes
-- Terrain : on compte ce qui est écrit
local voxels, waterVoxels, blocks = 0, 0, 0
roblox.implementMethod("Terrain", "SetMaterialColor", function() end)
roblox.implementMethod("Terrain", "WriteVoxels", function(_, region, cell, materials, fill)
	assert(cell == 4 and #materials == #fill, "bloc de terrain mal formé")
	local size = region.Size / 4
	assert(size.X == #materials and size.Y == #materials[1] and size.Z == #materials[1][1], "taille du bloc")
	blocks += 1
	voxels += size.X * size.Y * size.Z
	-- une colonne sur quatre suffit pour repérer l'eau
	for i = 1, #materials, 4 do
		for _, row in materials[i] do
			for _, m in row do
				if m == roblox.Enum.Material.Water then
					waterVoxels += 1
				end
			end
		end
	end
end)
Instance.new("Terrain").Parent = workspace
local began = os.clock()
task.spawn(load(place:GetService("ServerScriptService").Main))
print(string.format("      démarrage du serveur : %.1f s", os.clock() - began))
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
	local head = Instance.new("Part")
	head.Name = "Head"
	head.Parent = c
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

-- Attend les livraisons, ramasse, installe, pose les imprimantes
local function fetch()
	for _ = 1, 60 do
		local waiting = false
		for _, o in state().orders do
			waiting = waiting or not o.ready
		end
		if not waiting then
			break
		end
		run(1)
	end
	local plot = plotOf(me)
	go(me, plot.Colis.CFrame.Position)
	run(0.2)
	signal(plot.Colis.ProximityPrompt, "Triggered"):Fire(me)
	run(0.3)
	go(me, at(me, 5, 0))
	for _, o in table.clone(state().orders) do
		if o.id == "imprimantes" then
			local s = state()
			local done = false
			for z = 22, -22, -1 do
				for _, x in { 10, -10, 9, -9, 11, -11 } do
					if not done and Config.canPlace("imp" .. (s.levels.imprimantes + 1), { x, z, 0 }, s.levels.base, s.layout, s.levels.imprimantes) then
						done = true
						place:GetService("ReplicatedStorage").Remotes.Place:FireServer("nouvelle", x, z, 0)
					end
				end
			end
			assert(done, "aucune place pour l'imprimante")
		elseif o.carried then
			signal(plot[o.id].Anchor.ProximityPrompt, "Triggered"):Fire(me)
		end
	end
	run(0.3)
end

local function desk()
	go(me, at(me, Config.Computer[1], Config.Computer[2] - 4))
end

-- Export pour l'aperçu visuel
local function dump(inst)
	local o = { class = inst.ClassName, name = inst.Name, kids = {} }
	for _, k in { "Position", "Size", "AnchorPoint", "BackgroundColor3", "BackgroundTransparency", "Visible", "ZIndex", "Text", "TextSize", "TextWrapped", "TextColor3", "TextTransparency", "Font", "TextXAlignment", "Rotation", "CornerRadius", "Color", "Thickness", "Transparency", "Scale", "CellSize", "CellPadding", "AutomaticSize", "LayoutOrder", "Shape", "CFrame", "Material", "ClipsDescendants", "TextStrokeTransparency", "Range", "Brightness", "Enabled", "CastShadow" } do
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
local realRaining = Config.raining
Config.raining = function() -- temps sec pour les tests de police, la pluie a le sien
	return false
end
me = join(1)
Players.LocalPlayer = me
run(2)
check(plotOf(me) ~= nil, "un entrepôt est attribué")
print(string.format("      monde et terrain prêts : %.1f s", os.clock() - began))
-- Lune ne connaît pas les soudures : on note les écarts pour les appliquer avant une image
local welds = {}
for _, w in workspace:GetDescendants() do
	if w.ClassName == "WeldConstraint" and w:FindFirstAncestor("Vivant") then
		table.insert(welds, { a = w.Part0, b = w.Part1, gap = w.Part0.CFrame:Inverse() * w.Part1.CFrame })
	end
end
check(#welds > 100, "voitures et passants soudés")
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
do -- le test tourne à 10 images par seconde : le jeu doit s'alléger tout seul
	local map, light = workspace.Carte, place:GetService("Lighting")
	check(not map:FindFirstChild("Details") and not light.GlobalShadows, "graphismes allégés si le jeu rame")
	for _, b in gui:GetDescendants() do
		if b.ClassName == "TextButton" and string.find(b.Text, "Graphismes", 1, true) then
			signal(b, "Activated"):Fire()
		end
	end
	client(20)
	check(map:FindFirstChild("Details") and light.GlobalShadows, "le choix du joueur est gardé")
	local parts, shadows = 0, 0
	for _, d in workspace:GetDescendants() do
		if d:IsA("BasePart") then
			parts += 1
			shadows += if d.CastShadow then 1 else 0
		end
	end
	print(`      {parts} pièces, {shadows} avec ombre`)
end
do
	local roof = plotOf(me).Murs.Toit:GetChildren()[1]
	local old = workspace.CurrentCamera.CFrame
	local function look(x, y, z)
		workspace.CurrentCamera.CFrame = roblox.CFrame.new(at(me, x, z) + roblox.Vector3.new(0, y, 0))
		client(0.3)
		return roof.LocalTransparencyModifier
	end
	go(me, at(me, 5, 0))
	check(look(0, 20, 0) == 1 and look(0, 6, 0) == 0, "le toit s'efface si la caméra est au-dessus")
	go(me, at(me, 0, -40))
	check(look(0, 20, 0) == 0, "le toit est là vu de dehors")
	workspace.CurrentCamera.CFrame = old
end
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
check(plotOf(me):GetAttribute("Petite") and not plotOf(me):FindFirstChild("Tapis"), "on commence avec une petite imprimante, sans tapis")
check(state().cash == 60 and state().levels.papier == 0 and #state().orders == 1, "commander du papier")
buyEvent:FireServer("papier")
run(0.3)
check(state().cash == 60 and #state().orders == 1, "pas de double commande")
client(0.3)
fetch()
check(state().levels.papier == 1 and #state().orders == 0, "livraison, ramassage et installation")
for _, bad in { "nimporte", 12, {}, "gravure", "imprimeurs", "robux:passVip", "greve", "passVip" } do
	buyEvent:FireServer(bad)
end
run(0.3)
check(state().cash == 60 and state().levels.passVip == 0, "achats invalides ou trop chers refusés")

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

-- Fournitures : sans feuilles la presse s'arrête, un paquet la relance
while state().sheets > 0 do
	go(me, at(me, 0, -16))
	if state().bag >= 20 then
		sellAt(me, 1)
	end
	run(1)
end
sellAt(me, 1)
local stuck = state().stock
run(10)
check(state().stock == stuck and state().sheets == 0, "plus de feuilles : la presse s'arrête")
for _, id in { "feuilles", "cartouches" } do
	buyEvent:FireServer(id)
end
run(0.3)
check(#state().orders == 2 and state().sheets == 0, "les fournitures mettent du temps à arriver")
fetch()
check(state().sheets > 0 and state().ink > 0, "les fournitures sont rangées")
buyEvent:FireServer("feuilles")
buyEvent:FireServer("cartouches")
fetch()

-- Placement
buyEvent:FireServer("imprimantes")
run(0.3)
check(#state().orders == 1, "imprimante d'appoint commandée")
local placeEvent = place:GetService("ReplicatedStorage").Remotes.Place
placeEvent:FireServer("nouvelle", 10, 0, 0)
run(0.3)
check(state().levels.imprimantes == 0, "impossible de poser avant la livraison")
run(20)
go(me, plotOf(me).Colis.CFrame.Position)
signal(plotOf(me).Colis.ProximityPrompt, "Triggered"):Fire(me)
run(0.3)
check(me.Character:FindFirstChild("Carton") ~= nil, "le joueur porte un carton")
go(me, at(me, 5, 0))
client(0.3)
snap("hud_placement", gui)
for _, bad in { { 0, 0 }, { 16, 8 }, { 100, 0 }, { 0 / 0, 1 }, { -13, 17 } } do
	placeEvent:FireServer("nouvelle", bad[1], bad[2], 0)
end
run(0.3)
check(state().levels.imprimantes == 0, "emplacements occupés ou invalides refusés")
fetch()
check(state().levels.imprimantes == 1 and #plotOf(me).Imprimantes:GetChildren() == 1, "imprimante posée")
placeEvent:FireServer("papier", -16, 9, 180)
placeEvent:FireServer("presse", 16, 0, 0)
run(0.3)
check(state().layout.papier and state().layout.papier[2] == 9 and not state().layout.presse, "les machines se déplacent, sauf la presse")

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
go(me, at(me, 0, -4)) -- laisse retomber la suspicion des ventes d'avant
while state().heat > 20 or state().rush do
	run(1)
end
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
signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.M }, false)
client(0.3)
check(gui:FindFirstChild("Carte", true).Visible, "la carte s'ouvre")
snap("hud_carte", gui)
signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.M }, false)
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
			local c = Config.cost(line.id, state().levels[line.id], state().rebirths)
			if c and not Config.blockedBy(line.id, state().levels[line.id], state().levels.base) and (not bestCost or c < bestCost) then
				best, bestCost = line.id, c
			end
		end
		local nextBase = Config.cost("base", state().levels.base, state().rebirths)
		if nextBase and nextBase <= state().cash then
			best, bestCost = "base", nextBase
			table.insert(milestones, `[{Config.Bases[state().levels.base + 2].name} {math.round((now - start) / 60)} min]`)
		end
		if not best or bestCost > state().cash then
			return
		end
		buyEvent:FireServer(best)
		run(0.2)
		if best ~= "base" then
			fetch()
		end
	end
end
local function restock()
	for _, id in { "feuilles", "cartouches" } do
		local have = if id == "feuilles" then state().sheets else state().ink
		if have < Config.capacity(state().levels) * 2 then
			buyEvent:FireServer(id)
		end
	end
	run(0.2)
	if #state().orders > 0 and state().levels.magasinier == 0 then
		fetch()
	end
end
local repairs = 0
local function fix()
	if state().broken then
		repairs += 1
		if repairs == 1 then
			client(0.3)
			snap("hud_panne", gui)
			signal(plotOf(me):FindFirstChild("Reparer", true), "Triggered"):Fire(me)
			run(0.3)
			local cash = state().cash
			buyEvent:FireServer("reparateur")
			run(0.3)
			check(state().broken and state().fixAt and state().cash >= cash, "le réparateur est appelé, payé une seule fois")
			run(17)
			check(state().broken and plotOf(me):FindFirstChild("Reparateur") ~= nil, "il est dans la base et travaille")
			run(12)
			check(not state().broken and not plotOf(me):FindFirstChild("Reparateur"), "presse réparée, il repart")
		else
			buyEvent:FireServer("reparateur")
			run(23)
			assert(not state().broken, "la réparation ne marche pas")
		end
	end
end
while Config.realism(state().levels) < 100 and now - start < 9 * 3600 do
	go(me, at(me, 0, -16))
	run(0.5)
	fix()
	restock()
	buyAll()
	while true do -- petits réglages réguliers
		local cost = Config.cost("reglages", state().levels.reglages, state().rebirths)
		if not cost or cost > state().cash * 0.2 or Config.blockedBy("reglages", state().levels.reglages, state().levels.base) then
			break
		end
		buyEvent:FireServer("reglages")
		run(0.2)
	end
	for _, id in { "imprimantes", "magasinier", "imprimeurs", "guetteurs" } do
		local level = state().levels[id]
		local cost = Config.cost(id, level, state().rebirths)
		if cost and not Config.blockedBy(id, level, state().levels.base) and cost < state().cash / 2 then
			buyEvent:FireServer(id)
			run(0.2)
			if id == "imprimantes" then
				fetch()
			end
		end
	end
	go(me, at(me, 0, -16))
	local wait = 0
	while state().bag < Config.capacity(state().levels) * 0.8 and wait < 90 do
		run(1)
		wait += 1
	end
	run(9) -- trajet
	local pick = Config.bestBuyer(Config.realism(state().levels), state().tired)
	while state().heat + Config.heatGain(Config.Buyers[pick], state().levels, state().bag, state().wanted) >= 100 do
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
print(`      100 % atteint en {math.round((now - start) / 60)} min, {trips} ventes, {repairs} pannes, réglages {state().levels.reglages}`)
check(plotOf(me):FindFirstChild("Tapis") ~= nil and not plotOf(me):GetAttribute("Petite"), "le tapis arrive avec les vraies machines")
check(repairs > 0, "les pannes arrivent et se réparent")
check(state().levels.imprimeurs > 0 and state().levels.magasinier == 1, "les employés sont embauchés dès l'entrepôt")
do -- magasins et fontaine
	local home = me.Character.HumanoidRootPart.CFrame.Position
	local risk = 0
	local realRisk = Config.checkRisk
	Config.checkRisk = function()
		return risk
	end
	local function visit(i)
		go(me, Config.Shops[i].pos - Vector3.new(0, 0, math.sign(Config.Shops[i].pos.Z) * 4))
		run(0.1)
	end
	local function stay() -- la presse ne doit pas remplir le sac pendant la mesure
		return state().bag
	end
	fix()
	fillBag(Config.capacity(state().levels))
	buyEvent:FireServer("achat:sandwich")
	run(0.2)
	check(not state().buffs.sandwich, "pas d'achat à distance")
	visit(1)
	signal(workspace.Carte.Magasin1:FindFirstChildWhichIsA("ProximityPrompt", true), "Triggered"):Fire(me)
	client(0.3)
	check(gui:FindFirstChild("Magasin", true).Visible, "le magasin s'ouvre")
	snap("hud_magasin", gui)
	local bag = stay()
	buyEvent:FireServer("achat:sandwich")
	client(1)
	check(stay() == bag - Config.shopPrice(Config.Shops[1].items[1], state().levels), "les faux billets sont pris")
	check(gui:FindFirstChild("Controle", true).Visible and not gui:FindFirstChild("Magasin", true).Visible, "le contrôle s'affiche")
	snap("hud_controle", gui)
	signal(gui:FindFirstChild("Distraire", true), "Activated"):Fire()
	client(Config.CHECK_TIME + 0.5)
	check(state().buffs.sandwich and me.Character.Humanoid.WalkSpeed > Config.WALK_SPEED and not gui:FindFirstChild("Controle", true).Visible, "achat réussi, le joueur court plus vite")
	local slow = Config.interval(state().levels)
	buyEvent:FireServer("achat:cafe")
	run(Config.CHECK_TIME + 1)
	check(Config.interval(state().levels) < slow, "le café accélère les machines")
	run(200)
	check(not state().buffs.sandwich and me.Character.Humanoid.WalkSpeed == Config.WALK_SPEED and state().levels.cafe == 0, "les effets s'arrêtent")
	fix()
	fillBag(Config.capacity(state().levels))
	visit(2)
	buyEvent:FireServer("achat:casquette")
	run(Config.CHECK_TIME + 1)
	check(state().clothes.casquette == 2 and me.Character:FindFirstChild("Tenue"), "la casquette est portée")
	run(0.5)
	buyEvent:FireServer("achat:casquette")
	run(0.2)
	check(state().clothes.casquette == 1 and #me.Character.Tenue:GetChildren() == 0, "la casquette s'enlève")
	-- une réponse de dernière seconde compte encore
	risk = 1
	fix()
	fillBag(Config.capacity(state().levels))
	visit(2)
	buyEvent:FireServer("achat:lunettes")
	run(Config.CHECK_TIME + 0.4)
	check(not state().clothes.lunettes, "le vendeur attend la réponse")
	run(1)
	for _ = 1, 6 do
		if state().heat < 5 then
			fix()
			fillBag(Config.capacity(state().levels))
			visit(3)
			buyEvent:FireServer("achat:radio")
			run(Config.CHECK_TIME + 1)
		end
	end
	check(state().heat >= 20, "se faire prendre rend suspect")
	bag = stay()
	buyEvent:FireServer("achat:radio")
	run(0.2)
	check(stay() == bag, "le vendeur fâché refuse")
	Config.checkRisk = realRisk
	check(realRisk(Config.Checks[4], 100) == 0.05 and realRisk(Config.Checks[4], 0) == 0.9, "risque selon le réalisme")
	run(300)
	-- fontaine
	fix()
	fillBag(Config.capacity(state().levels))
	go(me, Vector3.new(15, 0, 0))
	bag = stay()
	signal(workspace.Carte.Fontaine.ProximityPrompt, "Triggered"):Fire(me)
	client(1)
	check(stay() < bag and state().crowd > 0 and state().fame > 0, "lancer des billets attire la foule")
	assert(workspace:FindFirstChild("Passant"), "la foule est visible")
	snap("hud_fontaine", gui)
	go(me, Vector3.new(120, 0, 0))
	run(3)
	check(state().crowd == 0 and not state().raid, "partir à temps disperse la foule")
	go(me, Vector3.new(15, 0, 0))
	signal(workspace.Carte.Fontaine.ProximityPrompt, "Triggered"):Fire(me)
	run(19)
	check(state().raid, "rester trop longtemps attire la police")
	go(me, at(me, 0, 0))
	run(1)
	check(not state().raid, "rentrer sème la police")
	client(0.2)
	assert(not workspace:FindFirstChild("Passant"), "la foule est partie")
	run(300)
	go(me, home - Vector3.new(0, 3, 0))
	run(0.2)
end
do -- commerces : acheter, laisser tourner, relever
	local home = me.Character.HumanoidRootPart.CFrame.Position
	local front = Config.Fronts[1]
	assert(state().levels.lavage == 0, "lavage déjà acheté")
	buyEvent:FireServer("lavage")
	run(0.2)
	check(state().levels.lavage == 1, "un commerce s'achète")
	local prompt = workspace.Carte.Commerce_lavage:FindFirstChildWhichIsA("ProximityPrompt", true)
	local spot = prompt.Parent.CFrame.Position
	signal(prompt, "Triggered"):Fire(me)
	run(60)
	check(not state().stats.caisse or state().stats.caisse == 0, "caisse impossible à relever de loin")
	go(me, spot)
	run(0.1)
	local rate = Config.frontRate(front, 1, state().rebirths)
	signal(prompt, "Triggered"):Fire(me)
	run(0.1)
	check(state().stats.caisse == 1 and state().tills.lavage < rate / 20 and rate > 0, "la caisse se relève")
	run(Config.TILL_MINUTES * 60 + 60)
	signal(prompt, "Triggered"):Fire(me)
	run(0.1)
	check(state().stats.caisse == 2, "caisse pleine relevée")
	go(me, home - Vector3.new(0, 3, 0))
	run(0.2)
end
print(`      équipe : {state().levels.imprimeurs} imprimeurs, {state().levels.guetteurs} guetteurs, {state().levels.imprimantes} imprimantes`)
go(me, at(me, 30, 60))
client(0.3)
check(Config.inBase(Vector3.new(30, 3, 60), 2) and not Config.inBase(Vector3.new(30, 3, 60), 1), "l'entrepôt est bien plus grand que la maison")
check(Config.canPlace("imp1", { 34, 50, 0 }, 2, {}, 0) and not Config.canPlace("imp1", { 10, 36, 0 }, 2, {}, 0) and not Config.canPlace("imp1", { 20, 74, 0 }, 2, {}, 0), "le fond de l'entrepôt : place libre, postes et étagères réservés")
check(state().levels.base == 3, "toutes les bases sont achetables")
check(Config.realism(state().levels) == 100, "le 100 % est atteignable")

-- Police : attrapé puis échappé
local function force()
	-- vend sac après sac sans attendre, avec l'avocat au niveau actuel
	for _ = 1, 60 do
		fix()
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
	seen.caught = nil
	local cash = state().cash
	while state().raid do
		run(0.1)
	end
	-- 15 % d'amende, moins ce que le livreur a gagné pendant ces quelques secondes
	print(`      argent avant {Config.money(cash)}, après {Config.money(state().cash)}`)
	check(seen.caught ~= nil and state().cash < cash and state().bag <= 1, "immobile : attrapé, amende")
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
do -- un rendez-vous dans la vallée, et c'est un piège : la police arrive de loin par la route
	local phone = place:GetService("ReplicatedStorage").Remotes.Phone
	local traps = {}
	for i, t in Config.Trust do
		traps[i], t.trap = t.trap, 1
	end
	local far
	for _ = 1, 400 do
		if state().deal then
			break
		end
		fix()
		go(me, at(me, 0, -16))
		run(5)
		for _, o in state().offers do
			if Config.DealSpots[o.spot].far and not state().deal and not state().raid then
				far = o.spot
				phone:FireServer("accepter", o.id)
				run(0.2)
				break
			elseif not Config.DealSpots[o.spot].far then
				phone:FireServer("refuser", o.id)
			end
		end
	end
	assert(far and state().deal, "aucune offre hors de la ville")
	fix()
	fillBag(state().deal.count)
	local spot = (Config.dealFrame(far) * CFrame.new(0, 0, -4)).Position
	-- suivre la flèche à pied mène au rendez-vous
	local pos, steps = at(me, 0, -30), 0
	go(me, pos)
	client(0.3)
	while (pos - spot).Magnitude > 8 and steps < 900 and state().deal do
		steps += 1
		local goal = workspace.Objectif.CFrame.Position
		local d = (goal - pos) * Vector3.new(1, 0, 1)
		pos += d.Unit * math.min(3, d.Magnitude)
		go(me, pos)
		client(0.1)
	end
	check((pos - spot).Magnitude <= 8, `la flèche mène à « {Config.DealSpots[far].name} » en {steps * 3} studs`)
	go(me, spot)
	signal(workspace.Carte["Rendezvous" .. far]:FindFirstChild("ProximityPrompt", true), "Triggered"):Fire(me)
	run(0.2)
	local car = workspace:FindFirstChild("Police")
	check(state().raid and car, "piège : descente dans la vallée")
	local gap = (car:GetAttribute("But").Position - spot).Magnitude
	check(gap > 180 and gap < 330, `la police part de loin ({math.floor(gap)} studs)`)
	go(me, at(me, 0, 0))
	run(1)
	check(not state().raid, "à l'abri dans la base")
	for i, t in Config.Trust do
		t.trap = traps[i]
	end
end
go(me, at(me, 0, -16))
client(3)
check(state().cash > 0, "l'argent rentre")
if out then
	desk()
	signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.F }, false)
	client(0.2)
	snap("hud_atelier", gui)
	desk()
	signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.F }, false)
	local computer = gui:FindFirstChild("Accueil", true).Parent
	check(not computer.Visible, "F ferme l'ordinateur")
	signal(plotOf(me):FindFirstChild("Ordinateur", true), "Triggered"):Fire(me)
	check(computer.Visible, "le bouton de l'ordinateur l'ouvre")
	go(me, at(me, 0, -40))
	client(0.3)
	check(not computer.Visible, "l'ordinateur se ferme quand on s'éloigne")
	signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.F }, false)
	check(not computer.Visible, "impossible de l'ouvrir de loin")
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
		if i >= 3 then
			local full = Config.newLevels()
			full.imprimeurs, full.magasinier, full.guetteurs = if i == 3 then 4 else 8, 1, 2
			World.setTeam(p, full)
		end
		for _, line in Config.Lines do
			World.setGear(p, line.id, Config.Bases[i].limit)
		end
	end
	World.setBase(World.makePlot(copies, 5), 0) -- le tout début de partie
	for level = 1, 3 do
		local stand = Instance.new("Part")
		stand.Transparency = 1
		stand.CFrame = CFrame.new(20 + level * 9, 3, -40)
		stand.Parent = Instance.new("Folder")
		stand.Parent.Parent = copies
		World.ride(stand, level)
	end
	snap("bases", copies)
	for _, w in welds do
		w.b.CFrame = w.a.CFrame * w.gap
	end
	local real = env.require(place:GetService("ServerScriptService").World)
	real.setTime(100)
	local Relief = env.require(place:GetService("ServerScriptService").Relief)
	print(`      terrain : {blocks} blocs, {voxels // 1000}k voxels dont {waterVoxels} d'eau`)
	check(blocks > 80 and voxels < 8e6 and waterVoxels > 200, "la vallée est écrite dans le terrain")
	local flat, peak = true, 0
	for i in Config.DealSpots do
		local p = Config.dealFrame(i).Position
		flat = flat and math.abs(Relief.height(p.X, p.Z)) < 0.6 and Relief.edge(p.X, p.Z) < 0.88
	end
	check(flat, "les rendez-vous sont sur du plat, dans la vallée")
	for i in Config.Roads do
		for _, p in Config.roadPath(i, 10) do
			local bridge = math.abs(p.X - Config.RIVER_X) < 34 and math.abs(p.Z) < 10
			if not bridge and Relief.height(p.X, p.Z) > 0 or Relief.edge(p.X, p.Z) > 0.9 then
				flat = false
			end
		end
	end
	check(flat, "aucune route n'est enterrée ni dans la montagne")
	for a = 0, 6.2, 0.1 do
		peak = math.max(peak, Relief.height(math.cos(a) * 790, math.sin(a) * 750))
	end
	check(peak > 110, "des sommets enneigés")
	if out then
		local grid = {}
		for x = -836, 836, 8 do
			local row = {}
			for z = -796, 796, 8 do
				table.insert(row, { math.round(Relief.height(x, z) * 10) / 10, Relief.kind(x, z).Name })
			end
			table.insert(grid, row)
		end
		fs.writeFile(out .. "/relief.json", serde.encode("json", grid))
	end
	snap("monde", workspace)
	real.setTime(Config.DAY_TIME + 120)
	check(place:GetService("Lighting").Brightness < 1.5, "les lumières s'allument la nuit")
	snap("nuit", workspace)
	real.setTime(100)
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
check(state().rebirths == 1 and state().cash < 100 and state().levels.presse == 0 and state().levels.imprimeurs == 0, "nouvelle identité")
client(1)
snap("hud_identite", gui)

-- Trottinette, succès, codes, cadeaux, nuit
local function press(what)
	buyEvent:FireServer(what)
	run(0.3)
end
local slow = Config.interval(state().levels)
press("talent:talVitesse")
check(state().levels.talVitesse == 1 and Config.interval(state().levels) < slow, "un point de talent accélère la presse")
press("talent:talVitesse")
press("talent:passVip")
check(state().levels.talVitesse == 1 and state().levels.passVip == 0, "pas de talent sans point")
press("peinture")
local wall = plotOf(me).Murs.Mur.Color
check(state().paint == 2 and math.abs(wall.B - Config.Paints[2].color.B) < 0.01, "les murs changent de couleur")
for _ = 1, 6 do
	run(0.3)
	press("peinture")
end
check(state().paint == 1, "la peinture or est réservée aux VIP")
run(0.3)
press("peinture")
local case
for _ = 1, 300 do
	case = workspace:FindFirstChild("Mallette")
	if case then
		break
	end
	run(1)
end
check(case ~= nil, "une mallette apparaît en ville")
do
	local cash = state().cash
	go(me, case:FindFirstChildWhichIsA("BasePart").CFrame.Position)
	run(1)
	check(state().cash >= cash + Config.cargo(state().levels, 1) and not workspace:FindFirstChild("Mallette"), "la mallette est ramassée")
end
check((state().trophies.vendre or 0) == 0 and state().stats.vendre > 200, "les statistiques survivent à la renaissance")
local before = state().cash
press("succes:vendre")
check(state().trophies.vendre == 1 and state().cash >= before + 2 * Config.cargo(state().levels, 1), "un succès paie sa récompense")
press("succes:nimporte")
for _ = 1, 5 do
	press("succes:vendre")
end
check(state().trophies.vendre <= 3, "un succès ne se prend pas à l'infini")
press("rouler")
check(not state().riding, "pas de trottinette sans l'acheter")
press("trottinette")
press("rouler")
local rider = me.Character
check(state().riding and rider.Humanoid.WalkSpeed == Config.Rides[1].speed and rider:FindFirstChild("Vehicule") ~= nil, "la trottinette accélère")
press("rouler")
check(not state().riding and rider.Humanoid.WalkSpeed == Config.WALK_SPEED and not rider:FindFirstChild("Vehicule"), "on descend de la trottinette")
do -- course autour de la vallée
	local start = workspace.Carte.Course
	local gates, length = Config.raceGates()
	go(me, gates[1])
	signal(start:FindFirstChildWhichIsA("ProximityPrompt", true), "Triggered"):Fire(me)
	run(0.3)
	check(state().race and state().riding, "la course démarre")
	client(0.2)
	assert(workspace:FindFirstChild("Porte"), "porte visible")
	local cash = state().cash
	for i = 2, #gates + 1 do
		local a, b = gates[i - 1], gates[(i - 1) % #gates + 1]
		for k = 1, 4 do
			go(me, a:Lerp(b, k / 4))
			run(length / #gates / 50 / 4)
		end
	end
	check(not state().race and state().raceBest > 0, "la course se termine")
	check(state().cash >= cash + Config.cargo(state().levels, state().rebirths), "médaille payée")
	go(me, gates[1])
	signal(start:FindFirstChildWhichIsA("ProximityPrompt", true), "Triggered"):Fire(me)
	run(0.3)
	press("rouler")
	run(0.3)
	check(not state().race, "descendre annule la course")
	local wet = 0
	for i = 1, 100 do
		wet += if realRaining(i * Config.WEATHER_TIME) then 1 else 0
	end
	check(wet == 28, "il pleut 28 % du temps")
	Config.raining = function()
		return true
	end
	client(0.2)
	local drops = 0
	for _, e in workspace.Ciel:GetChildren() do
		drops += if e.Enabled then 1 else 0
	end
	check(drops == 1, "pluie ou neige visible")
	Config.raining = function()
		return false
	end
	print(string.format("      tour de la vallée : %d studs", length))
end
do -- commerces
	for _, f in Config.Fronts do
		local cf = CFrame.lookAt(f.pos, f.look)
		local shop = workspace.Carte["Commerce_" .. f.id]
		for _, d in workspace.Carte:GetDescendants() do
			if d:IsA("BasePart") and d.CanCollide and d.Size.Y > 1.2 and not d:IsDescendantOf(shop) then
				local gap = cf:PointToObjectSpace(d.CFrame.Position)
				local wide = if f.id == "hotel" then 23 else 16
				assert(math.abs(gap.X) > wide or gap.Z > 9 or gap.Z < -16 or d.CFrame.Position.Y > 40, `{f.id} gêné par {d.Name} dans {d.Parent.Name}`)
			end
		end
	end
	local prompt = workspace.Carte.Commerce_lavage:FindFirstChildWhichIsA("ProximityPrompt", true)
	local before = state().stats.caisse
	check(state().levels.lavage == 0, "les commerces repartent à zéro avec une nouvelle identité")
	go(me, prompt.Parent.CFrame.Position)
	run(60)
	signal(prompt, "Triggered"):Fire(me)
	run(0.1)
	check(state().stats.caisse == before, "caisse fermée sans l'acheter")
end
do -- lingots cachés
	local value = Config.billValue(state().levels, state().rebirths)
	for i, p in Config.Ingots do
		local Relief = env.require(place:GetService("ServerScriptService").Relief)
		assert(Relief.edge(p[1], p[2]) < 0.97, "lingot hors de portée " .. i)
		assert(Relief.height(p[1], p[2]) < 30, "lingot trop haut " .. i)
	end
	for i, bar in workspace.Carte.Lingots:GetChildren() do
		for _, d in workspace.Carte:GetDescendants() do
			if d ~= bar and d:IsA("BasePart") and d.CanCollide then
				local gap = d.CFrame:PointToObjectSpace(bar.CFrame.Position)
				local half = d.Size / 2
				assert(math.abs(gap.X) > half.X or math.abs(gap.Y) > half.Y or math.abs(gap.Z) > half.Z, bar.Name .. " dans un mur")
			end
		end
	end
	local first = workspace.Carte.Lingots.Lingot2.CFrame.Position
	go(me, first)
	run(0.5)
	check(#state().found == 1 and Config.billValue(state().levels, state().rebirths) >= value, "un lingot caché trouvé")
	run(1)
	check(#state().found == 1, "un lingot ne compte qu'une fois")
	local saved = state().levels.lingots
	assert(saved == 1, "bonus appliqué")
	check(state().stats.lingot == 1 and state().stats.course == 1, "succès de la vallée comptés")
end
run(1)
before = state().sheets
press("code: bienvenue ")
check(state().sheets > before, "un code promo marche")
run(1)
before = state().sheets
press("code:BIENVENUE")
check(state().sheets <= before, "un code ne sert qu'une fois")
local taken = 0
for _ = 1, #Config.Gifts do
	while state().giftAt and state().giftAt > now do
		run(5)
	end
	before = state().cash
	press("cadeau")
	taken += if state().cash > before then 1 else 0
end
before = state().cash
press("cadeau")
check(taken == #Config.Gifts and not state().giftAt and state().cash < before + Config.cargo(state().levels, 1), "cadeaux de présence : cinq par jour, pas plus")
local seenNight, seenDay
for _ = 1, 700 do
	run(1)
	seenNight = seenNight or state().night
	seenDay = seenDay or not state().night
end
check(seenNight and seenDay, "le jour et la nuit alternent")

-- Gamepass et produits
buyEvent:FireServer("nimporte")
desk()
signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.F }, false)
inStudio = true
local value = Config.billValue(state().levels, state().rebirths)
for _, pass in Config.Passes do
	buyEvent:FireServer("robux:" .. pass.key)
end
run(0.3)
check(Config.billValue(state().levels, state().rebirths) == math.floor(value * 2 * 1.25) and Config.capacity(state().levels) == 40, "les gamepass s'appliquent")
inStudio = false
Config.Products[1].id = 777
local cash0 = state().cash
local receipt = { PlayerId = 1, PurchaseId = "achat-1", ProductId = 777 }
local decision
task.spawn(function()
	decision = receiptHandler(receipt)
end)
run(2)
local gained = state().cash - cash0
check(decision == roblox.Enum.ProductPurchaseDecision.PurchaseGranted and gained >= 5 * Config.cargo(state().levels, 1), "un pack d'argent est livré")
task.spawn(function()
	decision = receiptHandler(receipt)
end)
run(2)
check(state().cash - cash0 < gained * 1.5, "un reçu répété ne paie pas deux fois")
storeDown = true
receipt.PurchaseId = "achat-2"
task.spawn(function()
	decision = receiptHandler(receipt)
end)
run(10)
check(decision == roblox.Enum.ProductPurchaseDecision.NotProcessedYet, "achat non validé si la sauvegarde échoue")
storeDown = false
client(0.3)
client(0.2)
-- l'interface suit toujours le premier personnage, celui d'avant les reconnexions
Players.LocalPlayer.Character.HumanoidRootPart.CFrame = CFrame.new(at(me, Config.Computer[1], Config.Computer[2] - 4) + Vector3.new(0, 3, 0))
if not gui:FindFirstChild("Accueil", true).Parent.Visible then
	signal(plotOf(me):FindFirstChild("Ordinateur", true), "Triggered"):Fire(me)
end
client(0.3)
check(gui:FindFirstChild("Accueil", true).Parent.Visible, "l'ordinateur reste ouvert devant l'écran")
check(gui:FindFirstChild("Accueil", true).Visible, "l'ordinateur s'ouvre sur l'accueil")
snap("hud_accueil", gui)
signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.M }, false)
check(gui:FindFirstChild("Carte", true).Visible and not gui:FindFirstChild("Bureau", true).Visible, "la carte remplace l'ordinateur")
signal(place:GetService("UserInputService"), "InputBegan"):Fire({ KeyCode = roblox.Enum.KeyCode.F }, false)
check(not gui:FindFirstChild("Carte", true).Visible and gui:FindFirstChild("Bureau", true).Visible, "l'ordinateur remplace la carte")
for _, tab in { "succes", "talents", "robux", "equipe", "fournitures" } do
	for _, b in gui:GetDescendants() do
		if b.Name == "Onglet_" .. tab then
			signal(b, "Activated"):Fire()
		end
	end
	client(0.2)
	snap("hud_" .. tab, gui)
end

-- Retour le lendemain : cadeau et gains du livreur
Config.Passes[1].id = 555
ownedPass[555] = true
leave(me)
run(86400)
seen = {}
me = join(1)
Players.LocalPlayer = me
run(1)
place:GetService("ReplicatedStorage").Remotes.Ready:FireServer()
run(1)
check(seen.welcome and seen.welcome[3].gift > 0 and seen.welcome[3].offline > 0, "cadeau du jour et gains pendant l'absence")
check(state().levels.talVitesse == 1 and state().paint == 2, "talents et peinture sont sauvegardés")
check(state().clothes.casquette == 1, "les vêtements sont gardés")
check(#state().found == 1 and state().levels.lingots == 1, "le bonus des lingots est gardé au retour")
check(state().trophies.vendre >= 1 and state().stats.vendre > 200 and state().levels.trottinette == 1 and state().giftAt, "succès et trottinette gardés, cadeaux remis à zéro le lendemain")
before = state().sheets
press("code:BIENVENUE")
check(state().sheets <= before, "un code déjà utilisé reste utilisé après la reconnexion")
check(state().levels.passVip == 1 and state().levels.passArgent == 0, "un vrai pass est reconnu, un pass de test n'est pas gardé")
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
