--!strict
-- Construit toute la carte par code : place centrale, clients, entrepôts et machines.
local ReplicatedStorage = game:GetService("ReplicatedStorage")
local Lighting = game:GetService("Lighting")
local Config = require(ReplicatedStorage.Shared.Config)

local World = {}

World.PLOTS = 6
World.top = nil :: TextLabel?

local M = Enum.Material
local function rgb(r: number, g: number, b: number)
	return Color3.fromRGB(r, g, b)
end

type Props = { [string]: any }
local function part(parent: Instance, size: Vector3, cf: CFrame, color: Color3, material: Enum.Material?, props: Props?): Part
	local p = Instance.new("Part")
	p.Anchored = true
	p.TopSurface = Enum.SurfaceType.Smooth
	p.BottomSurface = Enum.SurfaceType.Smooth
	p.Size = size
	p.CFrame = cf
	p.Color = color
	p.Material = material or M.SmoothPlastic
	if props then
		for k, v in pairs(props) do
			(p :: any)[k] = v
		end
	end
	p.Parent = parent
	return p
end

-- Cylindre dont l'axe suit la hauteur (vertical) sauf si flat = true (axe X).
local function cylinder(parent: Instance, radius: number, height: number, cf: CFrame, color: Color3, material: Enum.Material?, flat: boolean?): Part
	local turn = if flat then CFrame.new() else CFrame.Angles(0, 0, math.rad(90))
	return part(parent, Vector3.new(height, radius * 2, radius * 2), cf * turn, color, material, { Shape = Enum.PartType.Cylinder })
end

local function sign(target: BasePart, str: string, color: Color3, face: Enum.NormalId, font: Enum.Font?): TextLabel
	local gui = Instance.new("SurfaceGui")
	gui.Name = "Sign"
	gui.Face = face
	gui.SizingMode = Enum.SurfaceGuiSizingMode.PixelsPerStud
	gui.PixelsPerStud = 30
	gui.Parent = target
	local label = Instance.new("TextLabel")
	label.Name = "Label"
	label.Size = UDim2.fromScale(0.94, 0.8)
	label.Position = UDim2.fromScale(0.03, 0.1)
	label.BackgroundTransparency = 1
	label.TextScaled = true
	label.Font = font or Enum.Font.FredokaOne
	label.TextColor3 = color
	label.Text = str
	label.Parent = gui
	return label
end

local function billboard(target: BasePart, offset: number, width: number, height: number, maxDistance: number): BillboardGui
	local gui = Instance.new("BillboardGui")
	gui.Name = "Info"
	gui.Size = UDim2.fromScale(width, height)
	gui.StudsOffsetWorldSpace = Vector3.new(0, offset, 0)
	gui.MaxDistance = maxDistance
	gui.LightInfluence = 0
	gui.Parent = target
	return gui
end

local function billboardText(gui: BillboardGui, name: string, y: number, h: number, str: string, color: Color3): TextLabel
	local t = Instance.new("TextLabel")
	t.Name = name
	t.Size = UDim2.fromScale(1, h)
	t.Position = UDim2.fromScale(0, y)
	t.BackgroundTransparency = 1
	t.TextScaled = true
	t.Font = Enum.Font.FredokaOne
	t.TextColor3 = color
	t.TextStrokeTransparency = 0.3
	t.TextStrokeColor3 = rgb(25, 25, 35)
	t.Text = str
	t.Parent = gui
	return t
end

local function person(parent: Instance, cf: CFrame, shirt: Color3, pants: Color3): Part
	local skin = rgb(245, 205, 160)
	part(parent, Vector3.new(0.95, 2, 0.95), cf * CFrame.new(-0.5, 1, 0), pants)
	part(parent, Vector3.new(0.95, 2, 0.95), cf * CFrame.new(0.5, 1, 0), pants)
	part(parent, Vector3.new(2, 2, 1), cf * CFrame.new(0, 3, 0), shirt)
	part(parent, Vector3.new(0.95, 2, 0.95), cf * CFrame.new(-1.5, 3, 0), skin)
	part(parent, Vector3.new(0.95, 2, 0.95), cf * CFrame.new(1.5, 3, 0), skin)
	local head = part(parent, Vector3.new(1.3, 1.2, 1.3), cf * CFrame.new(0, 4.6, 0), skin, nil, { Name = "Head" })
	local face = Instance.new("Decal")
	face.Texture = "rbxasset://textures/face.png"
	face.Face = Enum.NormalId.Front
	face.Parent = head
	return head
end

local function prompt(target: Instance, action: string, object: string, hold: number, distance: number): ProximityPrompt
	local p = Instance.new("ProximityPrompt")
	p.ActionText = action
	p.ObjectText = object
	p.HoldDuration = hold
	p.MaxActivationDistance = distance
	p.RequiresLineOfSight = false
	p.Parent = target
	return p
end

local METAL = rgb(120, 126, 138)
local DARK = rgb(52, 56, 68)
local WOOD = rgb(150, 104, 66)

-- Machines : le modèle change à chaque niveau. cf = centre au sol, l'avant regarde -Z.
local gear: { [string]: (Instance, CFrame, number, Color3) -> () } = {}

gear.presse = function(m, cf, level, color)
	if level == 0 then
		-- petite imprimante de maison sur une table
		part(m, Vector3.new(6, 0.4, 4), cf * CFrame.new(0, 2.4, 0), WOOD, M.WoodPlanks)
		for _, x in ipairs({ -2.6, 2.6 }) do
			for _, z in ipairs({ -1.6, 1.6 }) do
				part(m, Vector3.new(0.4, 2.2, 0.4), cf * CFrame.new(x, 1.1, z), WOOD, M.Wood)
			end
		end
		local white, black = rgb(240, 241, 244), rgb(44, 46, 54)
		part(m, Vector3.new(4.4, 0.9, 3), cf * CFrame.new(0, 3.05, 0.2), white)
		part(m, Vector3.new(3.7, 0.4, 0.2), cf * CFrame.new(0, 3.05, -1.32), rgb(18, 18, 22)) -- fente de sortie
		part(m, Vector3.new(3.6, 0.12, 1.3), cf * CFrame.new(0, 2.72, -1.8), black) -- bac de sortie
		part(m, Vector3.new(4.4, 0.5, 3), cf * CFrame.new(0, 3.75, 0.2), black)
		part(m, Vector3.new(4.2, 0.2, 2.2), cf * CFrame.new(0, 4.1, 0.5), white) -- couvercle du scanner
		part(m, Vector3.new(1.2, 0.35, 0.1), cf * CFrame.new(-1.3, 3.78, -1.34), rgb(90, 180, 255), M.Neon) -- écran
		for k, c in ipairs({ rgb(90, 230, 120), rgb(230, 230, 235), rgb(230, 230, 235) }) do
			part(m, Vector3.new(0.25, 0.25, 0.1), cf * CFrame.new(0.4 + k * 0.45, 3.78, -1.34), c, M.Neon)
		end
		part(m, Vector3.new(3.4, 1.7, 0.15), cf * CFrame.new(0, 4.7, 1.75) * CFrame.Angles(math.rad(18), 0, 0), black) -- bac à feuilles
		part(m, Vector3.new(3, 1.9, 0.12), cf * CFrame.new(0, 4.9, 1.65) * CFrame.Angles(math.rad(18), 0, 0), rgb(255, 255, 255))
		return
	end
	local w, h, d = 7 + level * 1.4, 3.5 + level * 0.9, 5 + level * 0.4
	local body = if level == 1 then rgb(214, 206, 184) elseif level == 2 then rgb(236, 238, 242) else DARK
	part(m, Vector3.new(w, h, d), cf * CFrame.new(0, h / 2, 0), body, if level >= 3 then M.Metal else M.SmoothPlastic)
	part(m, Vector3.new(w * 0.8, 0.5, 0.3), cf * CFrame.new(0, 3.3, -d / 2 - 0.1), rgb(20, 20, 26))
	part(m, Vector3.new(1.4, 0.8, 0.3), cf * CFrame.new(w / 2 - 1.2, h - 0.8, -d / 2 - 0.1), color, M.Neon)
	if level >= 3 then
		for i = 0, level - 2 do
			cylinder(m, 0.9, w + 0.8, cf * CFrame.new(0, h + 0.6, -1.6 + i * 1.9), METAL, M.DiamondPlate, true)
		end
		part(m, Vector3.new(w + 0.2, 0.4, d + 0.2), cf * CFrame.new(0, h * 0.72, 0), rgb(245, 196, 60))
	end
	if level >= 4 then
		for _, x in ipairs({ -1, 1 }) do
			cylinder(m, 0.8, 5, cf * CFrame.new(x * (w / 2 - 1.2), h + 2, d / 2 - 0.8), METAL, M.Metal)
		end
	end
	if level >= 5 then
		part(m, Vector3.new(4.4, 4.4, 4.4), cf * CFrame.new(0, h + 5, 0), color, M.ForceField, { Shape = Enum.PartType.Ball, CanCollide = false })
		part(m, Vector3.new(2.4, 2.4, 2.4), cf * CFrame.new(0, h + 5, 0), rgb(170, 230, 255), M.Neon, { Shape = Enum.PartType.Ball })
	end
end

gear.papier = function(m, cf, level, color)
	part(m, Vector3.new(6, 0.6, 5), cf * CFrame.new(0, 0.6, 0), WOOD, M.WoodPlanks)
	for i = 0, level do
		local x, z = -1.8 + (i % 3) * 1.8, if i < 3 then 1 else -1.2
		local h = 1 + level * 0.35
		local shade = Color3.fromRGB(215, 200, 160):Lerp(rgb(255, 255, 255), level / 5)
		part(m, Vector3.new(1.5, h, 1.9), cf * CFrame.new(x, 0.9 + h / 2, z), shade, M.Fabric)
		part(m, Vector3.new(1.55, 0.2, 0.5), cf * CFrame.new(x, 0.9 + h * 0.6, z), color)
	end
end

gear.encre = function(m, cf, level, color)
	part(m, Vector3.new(6, 0.4, 5), cf * CFrame.new(0, 0.2, 0), DARK, M.DiamondPlate)
	local inks = { rgb(120, 20, 60), rgb(40, 60, 170), color, rgb(250, 190, 50), rgb(70, 200, 120), rgb(190, 90, 250) }
	for i = 0, level do
		local x, z = -1.9 + (i % 3) * 1.9, if i < 3 then 1.1 else -1.1
		local h = if i < 3 then 3 else 2.2
		cylinder(m, 0.85, h, cf * CFrame.new(x, 0.4 + h / 2, z), METAL, M.Metal)
		cylinder(m, 0.7, 0.2, cf * CFrame.new(x, 0.5 + h, z), inks[i + 1], if level >= 3 then M.Neon else nil)
		cylinder(m, 0.9, 0.5, cf * CFrame.new(x, 0.4 + h / 2, z), inks[i + 1])
	end
end

gear.gravure = function(m, cf, level, color)
	part(m, Vector3.new(6, 0.5, 4), cf * CFrame.new(0, 2.6, 0), WOOD, M.WoodPlanks)
	for _, x in ipairs({ -2.6, 2.6 }) do
		part(m, Vector3.new(0.5, 2.4, 3.6), cf * CFrame.new(x, 1.2, 0), WOOD, M.Wood)
	end
	local colors = { rgb(250, 246, 228), rgb(190, 150, 100), rgb(140, 90, 50), rgb(205, 120, 70), rgb(190, 200, 214), rgb(160, 240, 255) }
	local mats = { M.SmoothPlastic, M.Cardboard, M.Wood, M.Metal, M.Metal, M.Glass }
	part(m, Vector3.new(4, 0.3 + level * 0.1, 1.9), cf * CFrame.new(0, 3.1, 0) * CFrame.Angles(math.rad(-12), 0, 0), colors[level + 1], mats[level + 1])
	if level >= 2 then
		cylinder(m, 0.12, 3, cf * CFrame.new(2.4, 4.2, 1), METAL, M.Metal)
		part(m, Vector3.new(2, 0.3, 0.6), cf * CFrame.new(1.6, 5.7, 0.6), color, M.Neon)
	end
end

gear.hologramme = function(m, cf, level, color)
	cylinder(m, 2.2, 1, cf * CFrame.new(0, 0.5, 0), DARK, M.Metal)
	if level == 0 then
		return
	end
	cylinder(m, 1.6, 0.3, cf * CFrame.new(0, 1.1, 0), color, M.Neon)
	local s = 1 + level * 0.6
	part(m, Vector3.new(s, s, s), cf * CFrame.new(0, 3.6, 0) * CFrame.Angles(math.rad(45), 0, math.rad(35)), color, M.ForceField, { CanCollide = false })
	part(m, Vector3.new(s * 0.45, s * 0.45, s * 0.45), cf * CFrame.new(0, 3.6, 0) * CFrame.Angles(math.rad(45), 0, math.rad(35)), rgb(255, 240, 160), M.Neon, { CanCollide = false })
	for i = 1, level - 2 do
		local a = i * math.pi * 2 / 3
		part(m, Vector3.new(0.8, 0.8, 0.8), cf * CFrame.new(math.cos(a) * 2.4, 3.6, math.sin(a) * 2.4), rgb(255, 150, 220), M.Neon, { Shape = Enum.PartType.Ball, CanCollide = false })
	end
end

gear.stockage = function(m, cf, level, color)
	if level <= 2 then
		part(m, Vector3.new(6, 0.5, 5), cf * CFrame.new(0, 0.4, 0), WOOD, M.WoodPlanks)
		for i = 0, level do
			part(m, Vector3.new(2, 1.8, 2), cf * CFrame.new(-2 + i * 2, 1.55, 0) * CFrame.Angles(0, i * 0.2, 0), color, M.Cardboard)
		end
		return
	end
	local s = 3 + (level - 2) * 1.1
	part(m, Vector3.new(s + 1, s, 4), cf * CFrame.new(0, s / 2, 0.5), DARK, M.Metal)
	part(m, Vector3.new(s, s - 0.8, 0.4), cf * CFrame.new(0, s / 2, -1.6), METAL, M.Metal)
	cylinder(m, 0.9, 0.5, cf * CFrame.new(0, s / 2, -2) * CFrame.Angles(0, math.rad(90), 0), color, M.Metal, true)
end

gear.livreur = function(m, cf, level, color)
	part(m, Vector3.new(7, 0.1, 6), cf * CFrame.new(0, 0.12, 0), rgb(70, 74, 84), M.Asphalt)
	if level == 0 then
		part(m, Vector3.new(1.2, 0.2, 1.2), cf * CFrame.new(0, 0.25, 0), rgb(240, 110, 40))
		cylinder(m, 0.35, 1.6, cf * CFrame.new(0, 1.1, 0), rgb(240, 110, 40))
		return
	end
	if level <= 2 then
		for _, x in ipairs({ -1.4, 1.4 }) do
			cylinder(m, 0.8, 0.3, cf * CFrame.new(x, 0.95, 0) * CFrame.Angles(0, math.rad(90), 0), rgb(25, 25, 30), nil, true)
		end
		part(m, Vector3.new(2.6, if level == 1 then 0.3 else 0.8, 0.5), cf * CFrame.new(0, 1.5, 0), color)
		part(m, Vector3.new(0.3, 1.5, 0.3), cf * CFrame.new(1.2, 2.2, 0), METAL)
		part(m, Vector3.new(0.3, 0.3, 1.8), cf * CFrame.new(1.2, 2.9, 0), DARK)
		part(m, Vector3.new(1.4, 1.2, 1.3), cf * CFrame.new(-1.3, 2.6, 0), WOOD, M.Cardboard)
		return
	end
	local trucks = if level == 5 then 2 else 1
	for t = 1, trucks do
		local z = if trucks == 2 then (t * 3 - 4.5) else 0
		local len = if level == 3 then 3.4 else 4.2
		part(m, Vector3.new(len, 2.8, 2.6), cf * CFrame.new(-1, 2.2, z), rgb(238, 240, 244))
		part(m, Vector3.new(len, 0.5, 2.7), cf * CFrame.new(-1, 2.2, z), color)
		part(m, Vector3.new(1.7, 2, 2.5), cf * CFrame.new(len / 2 - 0.1, 1.8, z), color)
		part(m, Vector3.new(0.2, 0.9, 2), cf * CFrame.new(len / 2 + 0.75, 2.2, z), rgb(150, 210, 240), M.Glass)
		for _, x in ipairs({ -2.2, len / 2 - 0.1 }) do
			cylinder(m, 0.6, 2.9, cf * CFrame.new(x, 0.75, z) * CFrame.Angles(0, math.rad(90), 0), rgb(25, 25, 30), nil, true)
		end
	end
end

gear.avocat = function(m, cf, level, color)
	part(m, Vector3.new(5, 0.4, 2.4), cf * CFrame.new(0, 2.6, -1), WOOD, M.WoodPlanks)
	part(m, Vector3.new(4.6, 2.4, 0.3), cf * CFrame.new(0, 1.2, -2), WOOD, M.Wood)
	if level > 0 then
		person(m, cf * CFrame.new(0, 0, 1), if level >= 3 then rgb(35, 40, 60) else color, rgb(40, 40, 50))
		for i = 1, level do
			part(m, Vector3.new(0.9, 0.3, 1.2), cf * CFrame.new(1.6, 2.65 + i * 0.3, -1), if i % 2 == 0 then color else rgb(60, 80, 130))
		end
		if level == 5 then
			part(m, Vector3.new(0.7, 1.2, 0.7), cf * CFrame.new(-1.8, 3.4, -1), rgb(255, 205, 70), M.Neon)
		end
	end
end

World.CRATE = CFrame.new(0, 0, -11)

export type Plot = {
	index: number,
	model: Model,
	cf: CFrame,
	sign: TextLabel,
	info: TextLabel,
	belt: Model, repairAt: Part,
	rebirths: number, repairPrompt: ProximityPrompt, smoke: Smoke, alarm: Part,
	paint: number, layout: Config.Layout, orders: { [string]: string }, onMove: ((Player, string) -> ())?,
	printers: Folder, team: Folder, parcels: Part, parcelTape: Part, parcelGui: BillboardGui, parcelLabel: TextLabel, parcelPrompt: ProximityPrompt,
	base: number, shell: Model, front: Part, screen: Part, infoPart: Part,
	baseTitle: TextLabel, basePrice: TextLabel, basePrompt: ProximityPrompt,
	stations: { [string]: { gear: Model, cf: CFrame, level: number, base: Part, anchor: Part, move: ProximityPrompt?, prompt: ProximityPrompt, title: TextLabel, price: TextLabel } },
	handPrompt: ProximityPrompt, pcPrompt: ProximityPrompt,
	crateLabel: TextLabel,
	stack: Part,
}

function World.setGear(plot: Plot, id: string, level: number)
	local line = Config.LineById[id]
	local s = plot.stations[id]
	s.level = level
	if id == "presse" then
		local small = level == 0
		s.cf = plot.cf * CFrame.new(0, 0.1, Config.pressZ(level))
		s.base.CFrame = s.cf * CFrame.new(0, 0.02, 0)
		s.anchor.CFrame = s.cf * CFrame.new(0, 3, if small then 3.4 else -3.4)
		local gui = s.base:FindFirstChild("Info") :: BillboardGui
		gui.StudsOffsetWorldSpace = Vector3.new(0, if small then 7.6 else 11, 0)
		-- le tapis et la lumière bleue arrivent avec la première vraie machine
		plot.belt.Parent = if small then nil else plot.model
		plot.model:SetAttribute("Petite", small)
	end
	s.gear:ClearAllChildren()
	gear[id](s.gear, s.cf, level, line.color)
	local cost = Config.cost(id, level, plot.rebirths)
	s.title.Text = `{line.icon} {line.names[level + 1]}`
	local blocked = Config.blockedBy(id, level, plot.base)
	local order = plot.orders[id]
	if order then
		s.price.Text = ({ route = "🚚 En livraison", pret = "📦 À récupérer dehors", porte = "🔧 Installe-la ici !" } :: any)[order]
		s.price.TextColor3 = rgb(255, 215, 120)
	elseif blocked then
		s.price.Text = `🔒 {blocked} {if blocked == "Entrepôt" then "requis" else "requise"}`
		s.price.TextColor3 = rgb(255, 150, 130)
	else
		s.price.Text = if cost then `Commander : {Config.money(cost)}` else "NIVEAU MAX"
		s.price.TextColor3 = if cost then rgb(130, 240, 140) else rgb(255, 210, 80)
	end
	local owned = plot.model:GetAttribute("Owner") ~= 0
	s.prompt.ActionText = if order == "porte" then "Installer" else "Commander"
	s.prompt.ObjectText = if order == "porte" then line.names[level + 2] elseif cost then `{line.names[level + 2]} ({Config.money(cost)})` else line.title
	s.prompt.Enabled = owned and cost ~= nil and (order == nil or order == "porte")
	if s.move then
		s.move.Enabled = owned
	end
end

local function wedge(parent: Instance, size: Vector3, cf: CFrame, color: Color3, material: Enum.Material)
	local w = Instance.new("WedgePart")
	w.Anchored = true
	w.Size = size
	w.CFrame = cf
	w.Color = color
	w.Material = material
	w.Parent = parent
end

-- Sol, quatre murs avec une entrée de 22 studs, et bordures
local function walls(m: Instance, cf: CFrame, half: number, back: number, h: number, color: Color3, material: Enum.Material, floor: Color3, floorMaterial: Enum.Material, trim: Color3)
	local depth, mid = back + 24, (back - 24) / 2
	part(m, Vector3.new(half * 2, 1, depth), cf * CFrame.new(0, -0.4, mid), floor, floorMaterial, { Name = "Floor" })
	part(m, Vector3.new(half * 2, h, 1), cf * CFrame.new(0, h / 2, back), color, material, { Name = "Mur" })
	local side = half - 11
	for _, x in ipairs({ -1, 1 }) do
		part(m, Vector3.new(1, h, depth), cf * CFrame.new(x * half, h / 2, mid), color, material, { Name = "Mur" })
		part(m, Vector3.new(side, h, 1), cf * CFrame.new(x * (11 + side / 2), h / 2, -24), color, material, { Name = "Mur" })
		part(m, Vector3.new(1.8, 1, depth), cf * CFrame.new(x * half, h + 0.4, mid), trim, M.Metal)
	end
	part(m, Vector3.new(half * 2 + 1.6, 1, 1.8), cf * CFrame.new(0, h + 0.4, back), trim, M.Metal)
end

local function lamp(m: Instance, cf: CFrame, size: Vector3, color: Color3)
	local l = part(m, size, cf, color, M.Neon)
	local light = Instance.new("PointLight")
	light.Range = 34
	light.Brightness = 0.8
	light.Color = color
	light.Parent = l
end

local shells: { (Instance, CFrame, number, number, number) -> () } = {}

-- Aménagement commun aux deux grandes bases : postes, étagères, bureau vitré, palettes, chariot
local function hall(m: Instance, cf: CFrame, half: number, h: number, back: number, accent: Color3, metal: Color3)
	local flat = { CanCollide = false }
	for _, d in ipairs(Config.Desks) do -- emplacements des imprimeurs, marqués au sol
		part(m, Vector3.new(9, 0.05, 9), cf * CFrame.new(d[1], 0.12, d[2]), accent, nil, flat)
		part(m, Vector3.new(8.2, 0.05, 8.2), cf * CFrame.new(d[1], 0.14, d[2]), metal, M.Concrete, flat)
	end
	for _, x in ipairs({ -32, -20, 20, 32 }) do -- étagères contre le mur du fond
		for _, px in ipairs({ -5, 5 }) do
			part(m, Vector3.new(0.5, 14, 4), cf * CFrame.new(x + px, 7, back - 4), rgb(60, 100, 180), M.Metal)
		end
		for level = 0, 2 do
			part(m, Vector3.new(10, 0.4, 4), cf * CFrame.new(x, 0.8 + level * 4.8, back - 4), rgb(240, 130, 50), M.Metal)
			for i = -1, 1 do
				if (level + i + x) % 4 ~= 1 then
					part(m, Vector3.new(2.6, 2.4 + (i + level) % 2, 2.8), cf * CFrame.new(x + i * 3.1, 2.5 + level * 4.8, back - 4), if (i + level) % 2 == 0 then rgb(196, 150, 100) else rgb(140, 200, 130), M.Cardboard)
				end
			end
		end
	end
	-- bureau du patron, vitré
	part(m, Vector3.new(20, 0.4, 11), cf * CFrame.new(0, 0.25, back - 6.5), WOOD, M.WoodPlanks)
	part(m, Vector3.new(20, 0.6, 11), cf * CFrame.new(0, 9, back - 6.5), metal, M.Metal)
	for _, x in ipairs({ -1, 1 }) do
		part(m, Vector3.new(0.3, 8.4, 11), cf * CFrame.new(x * 9.8, 4.6, back - 6.5), rgb(170, 220, 245), M.Glass, { Transparency = 0.6 })
		part(m, Vector3.new(6.6, 8.4, 0.3), cf * CFrame.new(x * 6.6, 4.6, back - 12), rgb(170, 220, 245), M.Glass, { Transparency = 0.6 })
	end
	part(m, Vector3.new(7, 0.5, 3), cf * CFrame.new(0, 3, back - 5), rgb(110, 66, 40), M.Wood)
	part(m, Vector3.new(6, 2.6, 2), cf * CFrame.new(0, 1.6, back - 5), rgb(90, 54, 34), M.Wood)
	part(m, Vector3.new(2.6, 4.6, 0.7), cf * CFrame.new(0, 3, back - 2.4), rgb(40, 40, 48), M.Fabric)
	-- palettes de billets et caisses le long des côtés
	for _, side in ipairs({ -1, 1 }) do
		for i, z in ipairs({ 26, 45, 63 }) do
			local p = cf * CFrame.new(side * (half - 4), 0, z)
			part(m, Vector3.new(5, 0.6, 5), p * CFrame.new(0, 0.3, 0), WOOD, M.WoodPlanks)
			part(m, Vector3.new(4.4, 1.6 + i, 4.4), p * CFrame.new(0, 1.4 + i / 2, 0), rgb(140, 200, 130), M.Fabric)
			part(m, Vector3.new(4.5, 1.65 + i, 0.8), p * CFrame.new(0, 1.4 + i / 2, 0), rgb(250, 246, 228), M.Fabric)
		end
	end
	-- chariot élévateur
	local f = cf * CFrame.new(-34, 0, -18)
	part(m, Vector3.new(3.4, 2, 5), f * CFrame.new(0, 1.6, 0), rgb(250, 190, 50), M.Metal)
	part(m, Vector3.new(3.4, 0.3, 3), f * CFrame.new(0, 6, 0.6), rgb(50, 52, 60), M.Metal)
	for _, x in ipairs({ -1.4, 1.4 }) do
		part(m, Vector3.new(0.3, 6.6, 0.3), f * CFrame.new(x, 3.6, -2.4), rgb(50, 52, 60), M.Metal)
		part(m, Vector3.new(0.3, 3.4, 0.3), f * CFrame.new(x, 4.3, 1.8), rgb(50, 52, 60), M.Metal)
		part(m, Vector3.new(0.5, 0.25, 3), f * CFrame.new(x * 0.6, 0.6, -4), METAL, M.Metal)
		for _, z in ipairs({ -1.6, 1.6 }) do
			cylinder(m, 0.8, 0.6, f * CFrame.new(x * 1.1, 0.8, z) * CFrame.Angles(0, 0, math.rad(90)), rgb(28, 28, 32), M.Rubber)
		end
	end
	-- câbles qui tiennent les écrans au-dessus de la presse
	for _, x in ipairs({ -19, -7, 5, 17 }) do
		part(m, Vector3.new(0.2, h - 15, 0.2), cf * CFrame.new(x, (h + 15) / 2, 23.2), rgb(50, 52, 60), M.Metal)
	end
end

-- Garage : tôle rouillée, porte enroulée, pneus et taches d'huile
shells[1] = function(m, cf, half, h, back)
	local rust = rgb(168, 122, 92)
	walls(m, cf, half, back, h, rust, M.CorrodedMetal, rgb(140, 140, 142), M.Concrete, rgb(96, 84, 78))
	cylinder(m, 1.2, 22, cf * CFrame.new(0, h - 1.6, -23), rgb(205, 208, 212), M.DiamondPlate, true)
	for i, p in ipairs({ { -9, -16, 2.2 }, { 11, 3, 1.6 }, { -10, 4, 1.3 } }) do
		cylinder(m, p[3], 0.05, cf * CFrame.new(p[1], 0.11 + i * 0.004, p[2]), rgb(58, 56, 58)).CanCollide = false
	end
	for i = 0, 2 do
		cylinder(m, 1.5, 0.9, cf * CFrame.new(half - 3, 0.55 + i * 0.9, -21), rgb(32, 32, 36), M.Rubber)
	end
	part(m, Vector3.new(4, 0.3, 1.4), cf * CFrame.new(-half + 3, 6, 22.6), WOOD, M.WoodPlanks)
	lamp(m, cf * CFrame.new(0, h - 0.8, 4), Vector3.new(6, 0.3, 0.6), rgb(255, 214, 150))
	part(m, Vector3.new(half * 2, 0.6, 0.6), cf * CFrame.new(0, h - 0.3, 4), rgb(96, 84, 78), M.Metal)
	part(m, Vector3.new(22, 0.3, 8), cf * CFrame.new(0, -0.1, -28), rgb(128, 128, 130), M.Concrete)
end

-- Maison : façade claire à pignon, fenêtres, parquet, tapis, jardin
shells[2] = function(m, cf, half, h, back)
	local cream, roof, white = rgb(240, 222, 188), rgb(172, 70, 56), rgb(250, 250, 250)
	walls(m, cf, half, back, h, cream, M.SmoothPlastic, rgb(178, 128, 82), M.WoodPlanks, roof)
	for _, x in ipairs({ -1, 1 }) do
		wedge(m, Vector3.new(1, 11, half), cf * CFrame.new(x * half / 2, h + 5.5, -24) * CFrame.Angles(0, math.rad(-90 * x), 0), cream, M.SmoothPlastic)
		local slope = math.atan2(11, half)
		part(m, Vector3.new(half / math.cos(slope) + 2.4, 1, 3.4), cf * CFrame.new(x * (half / 2 + 0.6), h + 5.9, -24.2) * CFrame.Angles(0, 0, -x * slope), roof, M.Slate)
		-- fenêtre de façade avec bac à fleurs
		local wx = x * (11 + (half - 11) / 2)
		part(m, Vector3.new(7, 5, 0.4), cf * CFrame.new(wx, 6, -24.6), white)
		part(m, Vector3.new(6, 4, 0.5), cf * CFrame.new(wx, 6, -24.7), rgb(255, 232, 160), M.Neon)
		part(m, Vector3.new(0.3, 4, 0.6), cf * CFrame.new(wx, 6, -24.8), white)
		part(m, Vector3.new(7, 0.9, 1.4), cf * CFrame.new(wx, 3, -25.2), WOOD, M.Wood)
		for i = -2, 2 do
			part(m, Vector3.new(1, 1, 1), cf * CFrame.new(wx + i * 1.3, 3.8, -25.2), if i % 2 == 0 then rgb(240, 90, 120) else rgb(255, 210, 80), nil, { Shape = Enum.PartType.Ball })
		end
		-- fenêtres intérieures sur les côtés
		for _, z in ipairs({ -9, 14 }) do
			part(m, Vector3.new(1.3, 4.4, 5.4), cf * CFrame.new(x * half, 8.6, z), white)
			part(m, Vector3.new(1.5, 3.6, 4.6), cf * CFrame.new(x * half, 8.6, z), rgb(170, 220, 245), M.Neon)
		end
		for i = 0, 3 do -- clôture
			part(m, Vector3.new(0.7, 2.6, 0.4), cf * CFrame.new(x * (18.4 + i * 1.9), 1, -31), white)
		end
		part(m, Vector3.new(7.4, 0.4, 0.3), cf * CFrame.new(x * 21.2, 1.6, -31), white)
	end
	cylinder(m, 1.7, 0.3, cf * CFrame.new(0, h + 5.6, -24.6) * CFrame.Angles(0, math.rad(90), 0), rgb(255, 232, 160), M.Neon, true)
	part(m, Vector3.new(4, 9, 4), cf * CFrame.new(half - 4, h + 4, 21), rgb(150, 82, 66), M.Brick)
	part(m, Vector3.new(15, 0.05, 9), cf * CFrame.new(0, 0.12, -17), rgb(150, 50, 70), M.Fabric, { CanCollide = false })
	part(m, Vector3.new(13.6, 0.05, 7.6), cf * CFrame.new(0, 0.15, -17), rgb(232, 196, 130), M.Fabric, { CanCollide = false })
	for _, z in ipairs({ -8, 8 }) do
		part(m, Vector3.new(half * 2, 0.8, 0.8), cf * CFrame.new(0, h + 0.2, z), WOOD, M.Wood)
		lamp(m, cf * CFrame.new(0, h - 1, z), Vector3.new(1.8, 1.8, 1.8), rgb(255, 226, 180))
	end
end

-- Entrepôt : briques, poutres, marquage au sol
shells[3] = function(m, cf, half, h, back)
	local trim = rgb(64, 68, 82)
	walls(m, cf, half, back, h, rgb(146, 88, 74), M.Brick, rgb(176, 178, 184), M.Concrete, trim)
	hall(m, cf, half, h, back, rgb(250, 205, 70), rgb(158, 160, 168))
	for _, z in ipairs({ -8, 14, 36, 58 }) do
		part(m, Vector3.new(half * 2, 1.2, 1.2), cf * CFrame.new(0, h + 0.2, z), trim, M.Metal)
		for _, x in ipairs({ -22, 0, 22 }) do
			lamp(m, cf * CFrame.new(x, h - 1, z), Vector3.new(8, 0.4, 1.4), rgb(255, 226, 180))
		end
		for _, x in ipairs({ -1, 1 }) do -- poteaux
			part(m, Vector3.new(1.6, h, 1.6), cf * CFrame.new(x * (half - 0.8), h / 2, z), trim, M.Metal)
		end
	end
	for _, x in ipairs({ -1, 1 }) do
		-- portes de quai et hautes fenêtres en façade
		part(m, Vector3.new(14, 11, 0.4), cf * CFrame.new(x * 28, 5.6, -24.6), rgb(214, 218, 224), M.DiamondPlate)
		for i = 1, 4 do
			part(m, Vector3.new(14, 0.25, 0.6), cf * CFrame.new(x * 28, i * 2.2, -24.7), rgb(150, 155, 165), M.Metal)
		end
		part(m, Vector3.new(15.4, 1, 1.6), cf * CFrame.new(x * 28, 11.6, -25), rgb(250, 205, 70), M.Metal)
		for i = -1, 1 do
			part(m, Vector3.new(6, 3.4, 0.5), cf * CFrame.new(x * 28 + i * 7.4, 18, -24.6), rgb(255, 232, 160), M.Neon)
		end
		part(m, Vector3.new(0.5, 0.05, 48), cf * CFrame.new(x * 5, 0.12, 44), rgb(250, 205, 70), nil, { CanCollide = false })
		-- cheminées
		cylinder(m, 1.8, 12, cf * CFrame.new(x * (half - 6), h + 6, back - 2), rgb(120, 72, 62), M.Brick)
	end
	for _, x in ipairs({ -8, 8 }) do
		part(m, Vector3.new(0.5, 0.05, 40), cf * CFrame.new(x, 0.12, -3), rgb(250, 205, 70), nil, { CanCollide = false })
	end
	for i, p in ipairs({ { -18, -21 }, { -15.4, -21 }, { 18, -21 } }) do
		part(m, Vector3.new(2.4, 2.4, 2.4), cf * CFrame.new(p[1], 1.3, p[2]) * CFrame.Angles(0, i * 0.2, 0), WOOD, M.WoodPlanks)
	end
end

-- Base secrète : métal sombre, néons, radar et grille lumineuse
shells[4] = function(m, cf, half, h, back)
	local steel, cyan = rgb(44, 50, 68), rgb(70, 220, 255)
	walls(m, cf, half, back, h, steel, M.DiamondPlate, rgb(34, 38, 52), M.Metal, rgb(28, 30, 42))
	local flat = { CanCollide = false }
	for _, x in ipairs({ -1, 1 }) do
		for _, y in ipairs({ 1.2, h - 2 }) do
			part(m, Vector3.new(0.3, 0.3, back + 22), cf * CFrame.new(x * (half - 0.6), y, (back - 24) / 2), cyan, M.Neon)
		end
		part(m, Vector3.new(0.6, h, 0.6), cf * CFrame.new(x * 11, h / 2, -24.7), cyan, M.Neon)
		part(m, Vector3.new(0.3, 0.05, 44), cf * CFrame.new(x * 8, 0.12, 0), cyan, M.Neon, flat)
		cylinder(m, 1.6, h + 6, cf * CFrame.new(x * half, (h + 6) / 2, -24), rgb(28, 30, 42), M.Metal)
		part(m, Vector3.new(2.2, 2.2, 2.2), cf * CFrame.new(x * half, h + 7, -24), rgb(255, 70, 90), M.Neon, { Shape = Enum.PartType.Ball })
	end
	hall(m, cf, half, h, back, cyan, rgb(40, 46, 64))
	for i = -2, 8 do
		part(m, Vector3.new(half * 2 - 2, 0.05, 0.15), cf * CFrame.new(0, 0.115, i * 9), rgb(60, 110, 200), M.Neon, flat)
	end
	for _, z in ipairs({ -8, 14, 36, 58 }) do
		part(m, Vector3.new(half * 2, 1.2, 1.2), cf * CFrame.new(0, h + 0.2, z), rgb(28, 30, 42), M.Metal)
		for _, x in ipairs({ -22, 0, 22 }) do
			lamp(m, cf * CFrame.new(x, h - 1, z), Vector3.new(9, 0.4, 1.2), rgb(180, 225, 255))
		end
	end
	-- antenne radar
	local dish = cf * CFrame.new(half - 6, h + 4, back - 4)
	cylinder(m, 0.5, 8, dish, METAL, M.Metal)
	cylinder(m, 4, 0.6, dish * CFrame.new(0, 5, -0.6) * CFrame.Angles(math.rad(-50), 0, 0), rgb(225, 230, 240), M.Metal)
	part(m, Vector3.new(1, 1, 1), dish * CFrame.new(0, 6.8, -2.8), rgb(255, 70, 90), M.Neon, { Shape = Enum.PartType.Ball })
end

-- Change le bâtiment et replace les machines contre ses murs
function World.setBase(plot: Plot, level: number)
	local info = Config.Bases[level + 1]
	local h, half = info.height, info.half
	plot.base = level
	plot.shell:ClearAllChildren()
	shells[level + 1](plot.shell, plot.cf, half, h, info.back)
	local paint = Config.Paints[plot.paint].color
	if paint then
		for _, d in ipairs(plot.shell:GetChildren()) do
			if d.Name == "Mur" then
				(d :: Part).Color = paint
			end
		end
	end
	part(plot.shell, Vector3.new(22, 0.06, 3), plot.cf * CFrame.new(0, 0.13, -22), rgb(80, 210, 120), M.Neon, { CanCollide = false, Transparency = 0.35 })
	plot.front.Size = Vector3.new(math.min(half * 2, 44), 4.4, 1.4)
	plot.front.CFrame = plot.cf * CFrame.new(0, h - (if level == 0 then -1.8 else 1), -24.6)
	local sh = if level == 0 then 5.6 else 7
	h = math.min(h, 16) -- dans les grandes bases, les écrans pendent au-dessus de la presse
	plot.screen.Size = Vector3.new(sh * 2.2, sh, 0.4)
	plot.screen.CFrame = plot.cf * CFrame.new(-13, h - 0.6 - sh / 2, 23.2)
	plot.infoPart.CFrame = plot.cf * CFrame.new(11, h - 1.6, 23.2)
	local upcoming = Config.Bases[level + 2]
	local price = Config.cost("base", level, plot.rebirths) or 0
	plot.baseTitle.Text = `{info.icon} {info.name}`
	plot.basePrice.Text = if upcoming then `Agrandir en {upcoming.name} : {Config.money(price)}` else "BASE MAX"
	plot.basePrompt.ObjectText = if upcoming then `{upcoming.name} ({Config.money(price)})` else info.name
	plot.basePrompt.Enabled = upcoming ~= nil and plot.model:GetAttribute("Owner") ~= 0
	for id in pairs(plot.stations) do
		World.placeStation(plot, id)
	end
end

local function spotFrame(plot: Plot, spot: Config.Spot): CFrame
	return plot.cf * CFrame.new(spot[1], 0.1, spot[2]) * CFrame.Angles(0, math.rad(spot[3]), 0)
end

function World.placeStation(plot: Plot, id: string)
	local s = plot.stations[id]
	s.cf = spotFrame(plot, Config.spotOf(plot.layout, id, plot.base))
	s.base.CFrame = s.cf * CFrame.new(0, 0.02, 0)
	s.anchor.CFrame = s.cf * CFrame.new(0, 3, -3.4)
	World.setGear(plot, id, s.level)
end

-- Imprimantes d'appoint, posées où le joueur veut
function World.setPrinters(plot: Plot, count: number)
	plot.printers:ClearAllChildren()
	for i = 1, count do
		local spot = plot.layout["imp" .. i]
		if spot then
			local cf = spotFrame(plot, spot)
			local m = Instance.new("Model")
			m.Name = "imp" .. i
			local body = part(m, Vector3.new(4.4, 2.4, 3.4), cf * CFrame.new(0, 1.2, 0), rgb(226, 228, 234))
			part(m, Vector3.new(4.6, 0.3, 3.6), cf * CFrame.new(0, 2.5, 0), rgb(74, 144, 226))
			part(m, Vector3.new(3.2, 0.2, 1.6), cf * CFrame.new(0, 1.1, -2.2), rgb(250, 246, 228))
			part(m, Vector3.new(3.2, 1.6, 0.2), cf * CFrame.new(0, 3.3, 1.2) * CFrame.Angles(math.rad(-15), 0, 0), rgb(255, 255, 255))
			part(m, Vector3.new(0.5, 0.3, 0.2), cf * CFrame.new(1.6, 2, -1.75), rgb(90, 240, 130), M.Neon)
			local move = prompt(body, "Déplacer", "Imprimante", 0, 6)
			move.KeyboardKeyCode = Enum.KeyCode.R
			move.Triggered:Connect(function(player)
				if plot.onMove then
					plot.onMove(player, "imp" .. i)
				end
			end)
			m.Parent = plot.printers
		end
	end
end

-- Employés visibles dans la base
function World.setTeam(plot: Plot, levels: Config.Levels)
	plot.team:ClearAllChildren()
	local strike = levels.greve > 0
	plot.team:SetAttribute("Greve", strike)
	local function worker(x: number, z: number, look: number, shirt: Color3, job: string)
		local m = Instance.new("Model")
		m.Name = job
		local head = person(m, plot.cf * CFrame.new(x, 0.1, z) * CFrame.Angles(0, math.rad(look), 0), shirt, rgb(50, 60, 90))
		part(m, Vector3.new(1.5, 0.4, 1.5), head.CFrame * CFrame.new(0, 0.7, 0), if job == "Imprimeur" then rgb(250, 200, 60) else shirt)
		local g = billboard(head, 1.7, 6, 1, 45)
		billboardText(g, "Title", 0, 1, if strike then "💤 Pas payé !" else job, if strike then rgb(255, 140, 120) else rgb(255, 255, 255))
		m.Parent = plot.team
	end
	for i = 1, math.min(levels.imprimeurs, #Config.Desks) do
		local d = Config.Desks[i]
		local desk = plot.cf * CFrame.new(d[1], 0.1, d[2])
		worker(d[1], d[2] + 2.6, 0, rgb(60, 110, 190), "Imprimeur")
		-- sa petite presse, avec les billets qui sortent
		part(plot.team, Vector3.new(7, 0.4, 3), desk * CFrame.new(0, 2.6, -0.6), WOOD, M.WoodPlanks)
		for _, x in ipairs({ -3, 3 }) do
			part(plot.team, Vector3.new(0.4, 2.4, 2.6), desk * CFrame.new(x, 1.3, -0.6), DARK, M.Metal)
		end
		part(plot.team, Vector3.new(3, 1.8, 2.4), desk * CFrame.new(-1.6, 3.7, -0.6), rgb(74, 144, 226), M.Metal)
		part(plot.team, Vector3.new(0.4, 0.3, 0.2), desk * CFrame.new(-0.6, 4, -1.9), if strike then rgb(255, 90, 90) else rgb(90, 240, 130), M.Neon)
		part(plot.team, Vector3.new(2, 0.9, 1.2), desk * CFrame.new(1.9, 3.2, -0.6), rgb(140, 200, 130), M.Fabric)
	end
	if levels.magasinier > 0 then
		worker(9, -27, 0, rgb(80, 160, 100), "Magasinier")
	end
	for i = 1, levels.guetteurs do
		worker(if i == 1 then -10 else 19, -28, 0, rgb(70, 60, 90), "Guetteur")
	end
end

-- Réparateur : bleu de travail, casquette et caisse à outils
function World.fixer(plot: Plot): Model
	local m = Instance.new("Model")
	m.Name = "Reparateur"
	local cf = CFrame.new()
	local head = person(m, cf, rgb(40, 90, 170), rgb(40, 90, 170))
	part(m, Vector3.new(1.5, 0.4, 1.5), head.CFrame * CFrame.new(0, 0.7, 0), rgb(250, 130, 40))
	part(m, Vector3.new(1.3, 0.15, 0.8), head.CFrame * CFrame.new(0, 0.6, -1), rgb(250, 130, 40))
	part(m, Vector3.new(0.7, 1, 1.8), cf * CFrame.new(2, 1.6, 0), rgb(210, 50, 50), M.Metal)
	billboardText(billboard(head, 1.9, 7, 1.1, 90), "Title", 0, 1, "🔧 Réparateur", rgb(255, 200, 120))
	for _, d in ipairs(m:GetChildren()) do
		(d :: Part).CanCollide = false
	end
	m.PrimaryPart = head
	m.Parent = plot.model
	return m
end

-- way : 0 dehors, 1 devant la presse. leaving : il repart
function World.moveFixer(plot: Plot, m: Model, way: number, leaving: boolean, time: number)
	local walking = way > 0 and way < 1
	local step = if walking then math.abs(math.sin(time * 9)) * 0.25 else 0
	local goal = if plot.stations.presse.level == 0 then -4 else 7
	local z = -36 + way * (goal + 36)
	m:PivotTo(plot.cf * CFrame.new(5.2, 4.7 + step, z) * CFrame.Angles(if way == 1 then -0.12 + math.sin(time * 10) * 0.08 else 0, if leaving then 0 else math.pi, 0))
end

function World.setBroken(plot: Plot, broken: boolean)
	plot.repairPrompt.Enabled = broken and plot.model:GetAttribute("Owner") ~= 0
	plot.smoke.Enabled = broken
	local small = plot.stations.presse.level == 0
	plot.alarm.CFrame = plot.cf * (if small then CFrame.new(2.6, 5.6, -4.5) else CFrame.new(5.5, 7.5, 12))
	plot.repairAt.CFrame = plot.cf * (if small then CFrame.new(4, 3, -5) else CFrame.new(5.5, 3, 8.4))
	plot.alarm.Transparency = if broken then 0 else 1
end

function World.setParcels(plot: Plot, count: number)
	plot.parcels.Transparency = if count > 0 then 0 else 1
	plot.parcels.CanCollide = count > 0
	plot.parcelTape.Transparency = plot.parcels.Transparency
	plot.parcelGui.Enabled = count > 0
	plot.parcelLabel.Text = `📦 {count} colis`
	plot.parcelPrompt.Enabled = count > 0 and plot.model:GetAttribute("Owner") ~= 0
end

function World.setStock(plot: Plot, stock: number, capacity: number)
	local fill = math.clamp(stock / capacity, 0, 1)
	local h = 0.1 + fill * 2.4
	plot.stack.Size = Vector3.new(4.4, h, 3.4)
	plot.stack.CFrame = plot.cf * World.CRATE * CFrame.new(0, 0.5 + h / 2, 0)
	plot.stack.Transparency = if stock > 0 then 0 else 1
	plot.crateLabel.Text = if stock >= capacity then `PLEIN ! {stock}/{capacity}` else `{stock}/{capacity} billets`
end

function World.makePlot(root: Instance, index: number): Plot
	local cf = Config.facing(Config.PlotSpots[index])
	local model = Instance.new("Model")
	model.Name = "Entrepot" .. index
	model:SetAttribute("Owner", 0)
	model:SetAttribute("Interval", 1)
	model:SetAttribute("Tier", 1)
	model:SetAttribute("Running", false)
	model:SetAttribute("CF", cf)
	local shellModel = Instance.new("Model")
	shellModel.Name = "Murs"
	shellModel.Parent = model

	local front = part(model, Vector3.new(44, 4.4, 1.4), cf * CFrame.new(0, 14.4, -24.6), rgb(64, 68, 82), M.Metal)
	local signLabel = sign(front, "GARAGE LIBRE", rgb(255, 220, 110), Enum.NormalId.Front)
	-- écran du fond avec le billet en cours
	local screen = part(model, Vector3.new(17.6, 8, 0.4), cf * CFrame.new(-13, 11, 23.2), rgb(24, 26, 34), nil, { Name = "Screen" })
	local screenGui = Instance.new("SurfaceGui")
	screenGui.Name = "BillGui"
	screenGui.Face = Enum.NormalId.Front
	screenGui.ZIndexBehavior = Enum.ZIndexBehavior.Sibling
	screenGui.CanvasSize = Vector2.new(528, 240)
	screenGui.SizingMode = Enum.SurfaceGuiSizingMode.FixedSize
	screenGui.Parent = screen
	sign(screen, "BLOXIE PRINT & CO.", rgb(255, 206, 70), Enum.NormalId.Back)
	local infoPart = part(model, Vector3.new(18, 2, 0.4), cf * CFrame.new(11, 13.4, 23.2), rgb(24, 26, 34))
	local info = sign(infoPart, "", rgb(255, 255, 255), Enum.NormalId.Front)

	local belt = Instance.new("Model")
	belt.Name = "Tapis"
	belt.Parent = model
	-- convoyeur
	part(belt, Vector3.new(4.4, 0.4, 20), cf * CFrame.new(0, 2.6, 1.5), rgb(40, 42, 50), M.Rubber)
	for _, x in ipairs({ -2.4, 2.4 }) do
		part(belt, Vector3.new(0.4, 0.8, 20), cf * CFrame.new(x, 2.7, 1.5), METAL, M.Metal)
		for _, z in ipairs({ -7, 1, 9 }) do
			part(belt, Vector3.new(0.5, 2.4, 0.5), cf * CFrame.new(x, 1.2, z), METAL, M.Metal)
		end
	end

	-- portique à lumière bleue : les billets révèlent leurs secrets en passant dessous
	local blue = rgb(70, 90, 255)
	for _, x in ipairs({ -3, 3 }) do
		part(belt, Vector3.new(0.6, 6.4, 0.8), cf * CFrame.new(x, 3.2, -2), DARK, M.Metal)
	end
	part(belt, Vector3.new(6.6, 0.8, 5), cf * CFrame.new(0, 6.6, -2), DARK, M.Metal)
	local tube = part(belt, Vector3.new(4.6, 0.25, 4.2), cf * CFrame.new(0, 6.1, -2), rgb(110, 100, 255), M.Neon)
	part(belt, Vector3.new(4.4, 3.2, 4.4), cf * CFrame.new(0, 4.4, -2), blue, M.Neon, { Transparency = 0.86, CanCollide = false, CanQuery = false, CastShadow = false })
	local uvLight = Instance.new("PointLight")
	uvLight.Color = blue
	uvLight.Range = 14
	uvLight.Brightness = 3
	uvLight.Parent = tube

	-- panneau pour agrandir la base, à côté de l'entrée
	local post = part(model, Vector3.new(0.6, 4, 0.6), cf * CFrame.new(-15, 1.8, -29), WOOD, M.Wood)
	part(model, Vector3.new(5, 3, 0.5), cf * CFrame.new(-15, 4.6, -29), rgb(245, 190, 60), M.WoodPlanks)
	local baseGui = billboard(post, 7, 11, 2.8, 90)
	local baseTitle = billboardText(baseGui, "Title", 0, 0.5, "", rgb(255, 255, 255))
	local basePrice = billboardText(baseGui, "Price", 0.5, 0.5, "", rgb(130, 240, 140))
	local basePrompt = prompt(post, "Agrandir la base", "", 0.6, 10)

	-- zone de livraison devant la base
	part(model, Vector3.new(7, 0.1, 6), cf * CFrame.new(14.5, 0.06, -29), rgb(250, 200, 60), nil, { CanCollide = false })
	part(model, Vector3.new(6, 0.12, 5), cf * CFrame.new(14.5, 0.07, -29), rgb(90, 92, 100), M.Concrete, { CanCollide = false })
	local parcels = part(model, Vector3.new(3.6, 3, 3), cf * CFrame.new(14.5, 1.6, -29), rgb(196, 150, 100), M.Cardboard, { Name = "Colis", Transparency = 1, CanCollide = false })
	local tape = part(model, Vector3.new(3.65, 3.05, 0.5), cf * CFrame.new(14.5, 1.6, -29), rgb(230, 200, 140), nil, { Transparency = 1, CanCollide = false })
	local parcelGui = billboard(parcels, 3, 8, 1.4, 120)
	parcelGui.Enabled = false
	local parcelLabel = billboardText(parcelGui, "Title", 0, 1, "", rgb(255, 215, 120))
	local parcelPrompt = prompt(parcels, "Récupérer", "Colis", 0.2, 10)
	parcelPrompt.Enabled = false
	local printers, team = Instance.new("Folder"), Instance.new("Folder")
	printers.Name, team.Name = "Imprimantes", "Equipe"
	printers.Parent, team.Parent = model, model

	-- caisse de sortie
	local crate = cf * World.CRATE
	part(model, Vector3.new(5.4, 0.4, 4.4), crate * CFrame.new(0, 0.3, 0), WOOD, M.WoodPlanks)
	for _, s in ipairs({ -1, 1 }) do
		part(model, Vector3.new(0.4, 2.2, 4.4), crate * CFrame.new(s * 2.5, 1.3, 0), WOOD, M.WoodPlanks)
		part(model, Vector3.new(5.4, 2.2, 0.4), crate * CFrame.new(0, 1.3, s * 2), WOOD, M.WoodPlanks)
	end
	local stack = part(model, Vector3.new(4.4, 0.1, 3.4), crate * CFrame.new(0, 0.6, 0), rgb(150, 205, 140), M.Fabric, { Name = "Stack", CanCollide = false, Transparency = 1 })
	cylinder(model, 5.5, 0.06, crate * CFrame.new(0, 0.12, 0), rgb(80, 210, 120), M.Neon).Transparency = 0.6
	local crateGui = billboard(stack, 4.5, 8, 2.4, 70)
	billboardText(crateGui, "Title", 0, 0.5, "📦 Ramasse ici", rgb(255, 255, 255))
	local crateLabel = billboardText(crateGui, "Count", 0.5, 0.5, "0/20 billets", rgb(130, 240, 140))

	-- bureau : l'ordinateur d'un côté, la table de dessin de l'autre
	local pc = cf * CFrame.new(Config.Computer[1], 0, Config.Computer[2])
	local grey = rgb(38, 40, 48)
	part(model, Vector3.new(3, 2, 0.25), pc * CFrame.new(0, 4.6, 0.7), grey)
	local display = part(model, Vector3.new(2.7, 1.7, 0.1), pc * CFrame.new(0, 4.6, 0.54), rgb(70, 170, 150), M.Neon, { Name = "Ecran" })
	sign(display, "BLOXIE OS", rgb(255, 249, 230), Enum.NormalId.Front)
	part(model, Vector3.new(0.4, 0.8, 0.3), pc * CFrame.new(0, 3.4, 0.8), grey)
	part(model, Vector3.new(1.4, 0.12, 0.9), pc * CFrame.new(0, 3.1, 0.7), grey)
	part(model, Vector3.new(2.2, 0.12, 0.8), pc * CFrame.new(0, 3.1, -0.8), rgb(225, 228, 234)) -- clavier
	part(model, Vector3.new(0.4, 0.15, 0.6), pc * CFrame.new(-1.5, 3.1, -0.8), rgb(225, 228, 234)) -- souris
	part(model, Vector3.new(0.9, 2.2, 2.2), pc * CFrame.new(-0.6, 1.2, 0.2), grey) -- tour
	part(model, Vector3.new(0.3, 0.3, 0.1), pc * CFrame.new(-0.6, 1.9, -0.92), rgb(90, 230, 120), M.Neon)
	billboardText(billboard(display, 2, 7, 1.3, 70), "Title", 0, 1, "💻 Ordinateur", rgb(140, 240, 220))
	local pcPrompt = prompt(display, "Utiliser", "Ordinateur", 0, 9)
	pcPrompt.Name = "Ordinateur"
	pcPrompt.KeyboardKeyCode = Enum.KeyCode.C
	pcPrompt.UIOffset = Vector2.new(0, -84)
	pcPrompt.Enabled = false

	-- table de dessin à la main
	local tableCf = cf * CFrame.new(-13, 0, 17)
	part(model, Vector3.new(9, 0.5, 3.6), tableCf * CFrame.new(-1, 2.8, 0), WOOD, M.WoodPlanks)
	for _, x in ipairs({ -5.2, 3.2 }) do
		part(model, Vector3.new(0.5, 2.6, 3), tableCf * CFrame.new(x, 1.3, 0), WOOD, M.Wood)
	end
	local pad = part(model, Vector3.new(3, 0.1, 1.5), tableCf * CFrame.new(1, 3.1, 0) * CFrame.Angles(0, 0.15, 0), rgb(250, 246, 228), M.Fabric)
	cylinder(model, 0.12, 1.6, tableCf * CFrame.new(2.9, 3.2, 0) * CFrame.Angles(0, 0.7, 0), rgb(225, 60, 55), nil, true)
	billboardText(billboard(pad, 2.6, 8, 1.3, 60), "Title", 0, 1, "✏️ Dessine à la main", rgb(255, 255, 255))
	local handPrompt = prompt(pad, "Dessiner un billet", "Table de dessin", 0, 9)
	handPrompt.Enabled = false

	-- panne de la presse : fumée, voyant rouge et bouton de réparation
	local alarm = part(model, Vector3.new(1.4, 1.4, 1.4), cf * CFrame.new(5.5, 7.5, 12), rgb(255, 70, 60), M.Neon, { Name = "Alarme", Shape = Enum.PartType.Ball, Transparency = 1, CanCollide = false })
	local smoke = Instance.new("Smoke")
	smoke.Color = rgb(70, 70, 76)
	smoke.Enabled = false
	smoke.Parent = alarm
	local repairAt = part(model, Vector3.new(1, 1, 1), cf * CFrame.new(5.5, 3, 8.4), rgb(255, 70, 60), nil, { Transparency = 1, CanCollide = false, CanQuery = false })
	local repairPrompt = prompt(repairAt, "Appeler un réparateur", "Presse en panne", 0.3, 12)
	repairPrompt.Name = "Reparer"
	repairPrompt.KeyboardKeyCode = Enum.KeyCode.Q
	repairPrompt.UIOffset = Vector2.new(0, -84)
	repairPrompt.Enabled = false

	local plot: Plot = {
		index = index, model = model, cf = cf, base = 0, paint = 1, rebirths = 0, belt = belt, repairAt = repairAt, repairPrompt = repairPrompt, smoke = smoke, alarm = alarm, layout = {}, orders = {}, onMove = nil,
		printers = printers, team = team, parcels = parcels, parcelTape = tape, parcelGui = parcelGui, parcelLabel = parcelLabel, parcelPrompt = parcelPrompt,
		shell = shellModel, front = front, screen = screen, infoPart = infoPart,
		baseTitle = baseTitle, basePrice = basePrice, basePrompt = basePrompt, sign = signLabel, info = info, stations = {},
		handPrompt = handPrompt, pcPrompt = pcPrompt, crateLabel = crateLabel, stack = stack,
	}
	for _, line in ipairs(Config.Lines) do
		local scf = cf
		local sm = Instance.new("Model")
		sm.Name = line.id
		local base = part(sm, Vector3.new(8, 0.2, 7), scf * CFrame.new(0, 0.02, 0), line.color, nil, { Name = "Base" })
		local gm = Instance.new("Model")
		gm.Name = "Gear"
		gm.Parent = sm
		local anchor = part(sm, Vector3.new(1, 1, 1), scf * CFrame.new(0, 3, -3.4), line.color, nil, { Name = "Anchor", Transparency = 1, CanCollide = false, CanQuery = false })
		local gui = billboard(base, if line.id == "presse" then 11 else 8.2, 10, 2.6, 60)
		sm.Parent = model
		-- la presse reste au bout du tapis, tout le reste se déplace
		local move: ProximityPrompt? = nil
		if line.id ~= "presse" then
			local mp = prompt(anchor, "Déplacer", line.title, 0, 7)
			mp.Name = "Deplacer"
			mp.KeyboardKeyCode = Enum.KeyCode.R
			mp.UIOffset = Vector2.new(0, 84)
			mp.Enabled = false
			mp.Triggered:Connect(function(player)
				if plot.onMove then
					plot.onMove(player, line.id)
				end
			end)
			move = mp
		end
		plot.stations[line.id] = {
			gear = gm, cf = scf, level = 0, base = base, anchor = anchor,
			prompt = prompt(anchor, "Commander", line.title, 0.25, 9), move = move,
			title = billboardText(gui, "Title", 0, 0.52, line.title, rgb(255, 255, 255)),
			price = billboardText(gui, "Price", 0.52, 0.48, "", rgb(130, 240, 140)),
		}
	end
	model.Parent = root
	World.setBase(plot, 0)
	return plot
end

export type Buyer = { prompt: ProximityPrompt, position: Vector3, label: TextLabel, beacon: Part }

-- Colonne de lumière et prix doublé sur le client à l'heure de pointe
function World.setRush(shop: Buyer, buyer, active: boolean)
	shop.beacon.Transparency = if active then 0.55 else 1
	shop.label.Text = if active then `🔥 paie x{buyer.mult * Config.RUSH_MULT} 🔥` else `paie x{buyer.mult}`
	shop.label.TextColor3 = if active then rgb(255, 170, 60) else rgb(130, 240, 140)
end

-- L'aire de jeux de Kévin : bac à sable, château, toboggan et balançoire
local function playground(m: Instance, cf: CFrame)
	part(m, Vector3.new(34, 0.2, 14), cf * CFrame.new(0, 0.02, 9), rgb(126, 190, 100), M.Grass)
	part(m, Vector3.new(12, 0.3, 9), cf * CFrame.new(-9, 0.1, 9), rgb(238, 212, 150), M.Sand)
	for _, e in ipairs({ { 0, -4.7, 12.6, 0.6 }, { 0, 4.7, 12.6, 0.6 }, { -6, 0, 0.6, 9 }, { 6, 0, 0.6, 9 } }) do
		part(m, Vector3.new(e[3], 0.9, e[4]), cf * CFrame.new(-9 + e[1], 0.45, 9 + e[2]), rgb(226, 90, 80), M.Wood)
	end
	for _, x in ipairs({ -11, -7 }) do -- château de sable
		cylinder(m, 0.9, 2.4, cf * CFrame.new(x, 1.3, 10), rgb(228, 196, 130), M.Sand)
	end
	part(m, Vector3.new(4, 1.5, 1), cf * CFrame.new(-9, 0.9, 10), rgb(228, 196, 130), M.Sand)
	part(m, Vector3.new(3, 0.4, 3), cf * CFrame.new(5, 5, 13), rgb(70, 130, 220))
	for _, x in ipairs({ 3.8, 6.2 }) do
		part(m, Vector3.new(0.4, 5, 0.4), cf * CFrame.new(x, 2.5, 14), rgb(250, 200, 60), M.Metal)
	end
	part(m, Vector3.new(2.4, 0.3, 8), cf * CFrame.new(5, 2.7, 8) * CFrame.Angles(math.rad(-37), 0, 0), rgb(240, 90, 90))
	for _, x in ipairs({ 9, 15 }) do
		part(m, Vector3.new(0.4, 7, 0.4), cf * CFrame.new(x, 3.5, 11), rgb(80, 180, 110), M.Metal)
	end
	part(m, Vector3.new(6.4, 0.4, 0.4), cf * CFrame.new(12, 7, 11), rgb(80, 180, 110), M.Metal)
	for _, x in ipairs({ 10.8, 13.2 }) do
		part(m, Vector3.new(0.15, 4.6, 0.15), cf * CFrame.new(x, 4.6, 11), DARK)
		part(m, Vector3.new(1.4, 0.2, 0.9), cf * CFrame.new(x, 2.2, 11), rgb(226, 90, 80))
	end
	for _, x in ipairs({ -8, 8 }) do
		part(m, Vector3.new(0.4, 10, 0.4), cf * CFrame.new(x, 5, 1.5), WOOD, M.Wood)
	end
end

local function buildBuyer(root: Instance, index: number, buyer): Buyer
	local cf = Config.facing(Config.BuyerSpots[index])
	local model = Instance.new("Model")
	model.Name = "Client_" .. buyer.id
	local wall = buyer.color:Lerp(rgb(245, 240, 230), 0.55)
	if index == 1 then
		playground(model, cf)
	else
		local h = 10 + index * 2
		part(model, Vector3.new(20, h, 12), cf * CFrame.new(0, h / 2, 8), wall, if index <= 2 then M.WoodPlanks else M.Concrete)
		part(model, Vector3.new(21.4, 1, 13.4), cf * CFrame.new(0, h + 0.5, 8), buyer.color, M.Metal)
		part(model, Vector3.new(4, 6.6, 0.4), cf * CFrame.new(0, 3.3, 1.9), rgb(60, 48, 44), M.Wood)
		for _, x in ipairs({ -6.4, 6.4 }) do
			part(model, Vector3.new(4.6, 3.6, 0.4), cf * CFrame.new(x, 4, 1.9), rgb(255, 232, 160), M.Neon)
			part(model, Vector3.new(5.4, 0.4, 0.8), cf * CFrame.new(x, 2, 1.7), rgb(240, 240, 240))
		end
		for i = -4, 4 do -- store rayé
			part(model, Vector3.new(2.2, 0.3, 3.4), cf * CFrame.new(i * 2.2, 7.2, 0.6) * CFrame.Angles(math.rad(-18), 0, 0), if i % 2 == 0 then buyer.color else rgb(250, 250, 250))
		end
	end
	if index == 5 then
		for _, x in ipairs({ -9, -3.4, 3.4, 9 }) do
			cylinder(model, 0.8, 16, cf * CFrame.new(x, 8, -1.4), rgb(240, 236, 226), M.Marble)
		end
	end
	local board = part(model, Vector3.new(17, 2.6, 0.6), cf * CFrame.new(0, 9.2, 1.5), rgb(34, 34, 46))
	sign(board, buyer.shop, buyer.color:Lerp(rgb(255, 255, 255), 0.35), Enum.NormalId.Front)
	cylinder(model, 5, 0.1, cf * CFrame.new(0, 0.14, -5), buyer.color, M.Neon).Transparency = 0.5
	local head = person(model, cf * CFrame.new(0, 0.1, -3.4), buyer.color, rgb(50, 54, 70))
	local gui = billboard(head, 3, 11, 3.6, 130)
	billboardText(gui, "Title", 0, 0.4, buyer.name, rgb(255, 255, 255))
	local multLabel = billboardText(gui, "Mult", 0.4, 0.32, `paie x{buyer.mult}`, rgb(130, 240, 140))
	local beacon = cylinder(model, 2, 90, cf * CFrame.new(0, 62, 8), rgb(255, 140, 40), M.Neon)
	beacon.Name = "Beacon"
	beacon.CanCollide = false
	beacon.CanQuery = false
	beacon.Transparency = 1
	billboardText(gui, "Min", 0.72, 0.28, if buyer.min == 0 then "accepte tout" else `réalisme {buyer.min} % minimum`, rgb(255, 215, 120))
	local p = prompt(head, "Vendre le sac", buyer.name, 0.4, 11)
	model.Parent = root
	return { prompt = p, position = (cf * CFrame.new(0, 0, -5)).Position, label = multLabel, beacon = beacon }
end

local function tree(root: Instance, x: number, z: number, s: number)
	cylinder(root, 0.8 * s, 7 * s, CFrame.new(x, 3.5 * s, z), rgb(110, 78, 54), M.Wood)
	part(root, Vector3.new(8, 7, 8) * s, CFrame.new(x, 9 * s, z), rgb(88, 158, 84), M.Grass, { Shape = Enum.PartType.Ball })
	part(root, Vector3.new(5.6, 5, 5.6) * s, CFrame.new(x + 1.4 * s, 12.4 * s, z), rgb(110, 180, 96), M.Grass, { Shape = Enum.PartType.Ball })
end

-- Ville ----------------------------------------------------------------------
-- Hasard fixe : la ville est la même sur tous les serveurs
local function noise(n: number): number
	return (math.sin(n * 127.1 + 11.7) * 43758.5453) % 1
end

local TOWER_COLORS = {
	rgb(206, 196, 180), rgb(150, 88, 74), rgb(92, 112, 142), rgb(186, 140, 104), rgb(110, 116, 128), rgb(224, 216, 204), rgb(74, 96, 116),
}
local ADS = { "BLOX COLA", "PIZZA 24H/24", "BLOXIE TV", "HÔTEL ROYAL", "BURGER BLOX", "CINÉMA" }

-- Immeuble : corps, bandeaux de fenêtres par étage, toit équipé
local function tower(root: Instance, x: number, z: number, w: number, d: number, h: number, seed: number, detailed: boolean)
	local m = Instance.new("Model")
	m.Name = "Immeuble"
	local color = TOWER_COLORS[math.floor(noise(seed) * #TOWER_COLORS) + 1]
	local glassy = noise(seed + 0.5) > 0.55
	local glass = if glassy then rgb(130, 190, 225) else rgb(72, 92, 120)
	part(m, Vector3.new(w, h, d), CFrame.new(x, h / 2, z), color, if glassy then M.Metal else M.Concrete)
	local floors = if detailed then 6 else 11
	local y = 8
	local k = 0
	while y < h - 3 do
		k += 1
		-- quelques étages sont allumés
		local lit = noise(seed * 3 + k) > 0.8
		part(m, Vector3.new(w + 0.3, if glassy then floors * 0.72 else floors * 0.45, d + 0.3), CFrame.new(x, y, z),
			if lit then rgb(255, 226, 150) else glass, if lit then M.Neon else M.Glass, { CanCollide = false, CastShadow = false })
		y += floors
	end
	if detailed and not glassy then -- montants entre les fenêtres
		local n = math.floor(w / 5)
		for i = 0, n do
			part(m, Vector3.new(0.9, h, d + 0.8), CFrame.new(x - w / 2 + i * w / n, h / 2, z), color, M.Concrete, { CanCollide = false })
		end
	end
	part(m, Vector3.new(w + 1.2, 1.4, d + 1.2), CFrame.new(x, h + 0.7, z), color:Lerp(rgb(30, 30, 40), 0.35), M.Concrete)
	local roof = math.floor(noise(seed + 2) * 4)
	if roof == 0 then
		cylinder(m, 2.6, 5, CFrame.new(x - w / 5, h + 6, z), WOOD, M.WoodPlanks)
		cylinder(m, 2.8, 0.6, CFrame.new(x - w / 5, h + 8.8, z), DARK, M.Metal)
		cylinder(m, 1.4, 3, CFrame.new(x - w / 5, h + 2.4, z), METAL, M.Metal)
	elseif roof == 1 then
		cylinder(m, 0.4, 16, CFrame.new(x, h + 9, z), METAL, M.Metal)
		part(m, Vector3.new(1.4, 1.4, 1.4), CFrame.new(x, h + 17.4, z), rgb(255, 60, 60), M.Neon, { Shape = Enum.PartType.Ball })
	elseif roof == 2 then
		part(m, Vector3.new(w * 0.55, 9, d * 0.55), CFrame.new(x, h + 5, z), color, M.Concrete)
		part(m, Vector3.new(w * 0.55 + 0.3, 3, d * 0.55 + 0.3), CFrame.new(x, h + 5.4, z), glass, M.Glass)
	else
		for i = -1, 1 do
			part(m, Vector3.new(3.4, 2.4, 4), CFrame.new(x + i * w / 4, h + 2.4, z), rgb(200, 204, 210), M.Metal)
		end
	end
	if detailed then
		-- rez-de-chaussée vitré des deux côtés et enseigne vers la rue
		part(m, Vector3.new(w - 3, 4.6, d + 0.8), CFrame.new(x, 2.5, z), rgb(255, 230, 170), M.Neon)
		part(m, Vector3.new(w + 1, 0.6, d + 4), CFrame.new(x, 5.4, z), TOWER_COLORS[math.floor(noise(seed + 7) * #TOWER_COLORS) + 1], M.Fabric)
		if noise(seed + 9) > 0.45 then
			local side = if z > 0 then 1 else -1
			local board = part(m, Vector3.new(w * 0.8, 6, 0.6), CFrame.lookAt(Vector3.new(x, h * 0.62, z + side * (d / 2 + 0.9)), Vector3.new(x, h * 0.62, z + side * 100)), rgb(26, 28, 44))
			sign(board, ADS[math.floor(noise(seed + 4) * #ADS) + 1], Color3.fromHSV(noise(seed + 5), 0.5, 1), Enum.NormalId.Front)
		end
	end
	m.Parent = root
end

local function car(parent: Instance, cf: CFrame, color: Color3, kind: number): Model
	local m = Instance.new("Model")
	m.Name = "Voiture"
	local free = { CanCollide = false, CanQuery = false, CanTouch = false }
	local body = part(m, Vector3.new(5, 1.7, 11), cf * CFrame.new(0, 1.7, 0), color, nil, free)
	if kind == 1 then -- camionnette
		part(m, Vector3.new(4.9, 3.2, 7.4), cf * CFrame.new(0, 4, 1.7), rgb(244, 244, 248), nil, free)
		part(m, Vector3.new(4.6, 1.9, 2.4), cf * CFrame.new(0, 3.3, -3), rgb(90, 130, 160), M.Glass, free)
	else
		part(m, Vector3.new(4.4, 1.6, 5.4), cf * CFrame.new(0, 3.3, 0.6), rgb(70, 100, 130), M.Glass, free)
		part(m, Vector3.new(4.2, 0.3, 4.6), cf * CFrame.new(0, 4.2, 0.6), color, nil, free)
		if kind == 2 then
			part(m, Vector3.new(2.2, 0.8, 1), cf * CFrame.new(0, 4.8, 0.6), rgb(255, 214, 70), M.Neon, free)
		end
	end
	for _, z in ipairs({ -3.4, 3.4 }) do
		cylinder(m, 0.95, 5.3, cf * CFrame.new(0, 0.97, z), rgb(26, 26, 30), nil, true).CanCollide = false
	end
	part(m, Vector3.new(4.4, 0.5, 0.2), cf * CFrame.new(0, 1.9, -5.55), rgb(255, 246, 205), M.Neon, free)
	part(m, Vector3.new(4.4, 0.5, 0.2), cf * CFrame.new(0, 1.9, 5.55), rgb(230, 50, 50), M.Neon, free)
	m.PrimaryPart = body
	m.Parent = parent
	return m
end

local function lampPost(root: Instance, x: number, z: number, toward: number)
	cylinder(root, 0.3, 13, CFrame.new(x, 6.5, z), DARK, M.Metal)
	part(root, Vector3.new(0.4, 0.4, 5), CFrame.new(x, 13, z + toward * 2.3), DARK, M.Metal)
	local bulb = part(root, Vector3.new(1.1, 0.4, 2.4), CFrame.new(x, 12.7, z + toward * 4), rgb(255, 236, 180), M.Neon)
	local light = Instance.new("PointLight")
	light.Color = rgb(255, 220, 160)
	light.Range = 26
	light.Brightness = 1.2
	light.Parent = bulb
end

local function bench(root: Instance, cf: CFrame)
	part(root, Vector3.new(5, 0.4, 1.6), cf * CFrame.new(0, 1.5, 0), WOOD, M.WoodPlanks)
	part(root, Vector3.new(5, 1.4, 0.3), cf * CFrame.new(0, 2.5, 0.8), WOOD, M.WoodPlanks)
	for _, x in ipairs({ -2, 2 }) do
		part(root, Vector3.new(0.4, 1.4, 1.5), cf * CFrame.new(x, 0.7, 0), DARK, M.Metal)
	end
end

-- Maison voisine, simple décor
local function neighbour(root: Instance, cf: CFrame, color: Color3)
	part(root, Vector3.new(30, 14, 26), cf * CFrame.new(0, 7, 0), color, M.WoodPlanks)
	for _, z in ipairs({ -1, 1 }) do
		wedge(root, Vector3.new(32, 9, 14.5), cf * CFrame.new(0, 18.5, z * 7.25) * CFrame.Angles(0, if z == 1 then math.pi else 0, 0), rgb(120, 66, 60), M.Slate)
	end
	part(root, Vector3.new(4, 7.4, 0.4), cf * CFrame.new(0, 3.7, -13.1), rgb(90, 60, 44), M.Wood)
	for _, x in ipairs({ -9, 9 }) do
		part(root, Vector3.new(6, 5, 0.3), cf * CFrame.new(x, 7.4, -13.1), rgb(250, 250, 250))
		part(root, Vector3.new(5, 4, 0.5), cf * CFrame.new(x, 7.4, -13.1), rgb(255, 230, 160), M.Neon)
	end
	part(root, Vector3.new(4.6, 0.1, 13), cf * CFrame.new(0, 0.06, -20), rgb(190, 186, 178), M.Concrete)
end

local function buildCity(root: Instance)
	local asphalt, line = rgb(66, 69, 80), rgb(244, 240, 224)
	local paint = { CanCollide = false, CanQuery = false, CastShadow = false }
	-- sols superposés, chacun un peu plus haut que le précédent
	part(root, Vector3.new(700, 4, 620), CFrame.new(0, -2.1, 0), rgb(112, 168, 92), M.Grass, { Name = "Ground" })
	part(root, Vector3.new(560, 0.5, 208), CFrame.new(0, -0.25, 0), rgb(186, 184, 182), M.Pavement)
	for _, s in ipairs({ -1, 1 }) do
		part(root, Vector3.new(560, 0.5, 126), CFrame.new(0, -0.26, s * 167), rgb(124, 182, 98), M.Grass)
		part(root, Vector3.new(560, 0.5, 40), CFrame.new(0, -0.25, s * 250), rgb(186, 184, 182), M.Pavement)
	end
	for _, r in ipairs({ { 0, 24 }, { 90, 20 }, { -90, 20 } }) do
		part(root, Vector3.new(540, 0.4, r[2]), CFrame.new(0, -0.15, r[1]), asphalt, M.Asphalt)
		for x = -260, 260, 14 do
			if math.abs(x) > 24 or r[1] ~= 0 then
				part(root, Vector3.new(6, 0.05, 0.6), CFrame.new(x, 0.08, r[1]), line, nil, paint)
			end
		end
	end
	for _, x in ipairs(Config.CrossStreets) do
		part(root, Vector3.new(16, 0.4, 180), CFrame.new(x, -0.16, 0), asphalt, M.Asphalt)
		for _, s in ipairs({ -1, 1 }) do
			for i = -3, 3 do -- passages piétons
				part(root, Vector3.new(1.2, 0.05, 4), CFrame.new(x + i * 2.1, 0.08, s * 15), line, nil, paint)
				part(root, Vector3.new(1.2, 0.05, 4), CFrame.new(x + i * 2.1, 0.08, s * 77), line, nil, paint)
			end
			-- feux tricolores
			local pole = CFrame.new(x + s * 10, 0, s * 14)
			cylinder(root, 0.3, 10, pole * CFrame.new(0, 5, 0), DARK, M.Metal)
			part(root, Vector3.new(1.2, 3.4, 1.2), pole * CFrame.new(0, 10, 0), rgb(34, 34, 40))
			for i, c in ipairs({ rgb(240, 70, 70), rgb(250, 190, 60), rgb(80, 220, 120) }) do
				part(root, Vector3.new(1.4, 0.7, 1.4), pole * CFrame.new(0, 12 - i, 0), c, M.Neon)
			end
		end
	end
	-- rond-point autour de la fontaine
	cylinder(root, 25, 0.4, CFrame.new(0, -0.12, 0), asphalt, M.Asphalt)
	cylinder(root, 14, 0.5, CFrame.new(0, 0, 0), rgb(214, 206, 194), M.Cobblestone)

	-- mobilier urbain
	for _, s in ipairs({ -1, 1 }) do
		for i, x in ipairs({ -210, -165, -115, -65, -26, 65, 115, 165, 210 }) do
			lampPost(root, x, s * 14, -s)
			if math.abs(x) ~= 26 then
				tree(root, x + 9, s * 17, 0.75)
				bench(root, CFrame.new(x - 5, 0, s * 19) * CFrame.Angles(0, if s > 0 then 0 else math.pi, 0))
			end
			lampPost(root, x + 4, s * 79, s)
			if i % 2 == 1 then
				cylinder(root, 0.8, 2.2, CFrame.new(x + 3, 1.1, s * 15), rgb(60, 110, 80), M.Metal) -- poubelle
			end
		end
		for _, x in ipairs({ -135, -45, 45, 135 }) do
			tree(root, x, s * 118, 0.8)
			for _, z in ipairs({ 152, 178, 204 }) do
				tree(root, x, s * z, 1)
			end
			part(root, Vector3.new(2, 2.4, 92), CFrame.new(x, 1.2, s * 169), rgb(84, 150, 80), M.Grass) -- haie
		end
		for i, x in ipairs({ -205, 205 }) do
			neighbour(root, Config.facing(Vector3.new(x, 0, s * 132)), Color3.fromHSV(noise(i + s * 3), 0.3, 0.95))
		end
		for i, x in ipairs({ -165, 165 }) do
			neighbour(root, Config.facing(Vector3.new(x, 0, s * 132)), Color3.fromHSV(noise(i + s * 9), 0.3, 0.95))
		end
		for i, x in ipairs({ -98, -78, 98, -186, 186 }) do -- voitures garées
			car(root, CFrame.new(x, 0, s * 80) * CFrame.Angles(0, math.rad(90 * s), 0), Color3.fromHSV(noise(i * 5 + s), 0.6, 0.85), i % 3)
		end
	end

	-- immeubles du centre, entre l'avenue et les rues résidentielles
	local seed = 1
	for _, s in ipairs({ -1, 1 }) do
		for _, block in ipairs({ -90, 0, 90 }) do
			for _, side in ipairs({ -18, 18 }) do
				seed += 1
				tower(root, block + side, s * 62, 27, 20, 38 + noise(seed + 20) * 62, seed, true)
			end
		end
		for _, x in ipairs({ -210, -166, 166, 210 }) do
			seed += 1
			tower(root, x, s * 42, 32, 34, 40 + noise(seed + 20) * 50, seed, true)
		end
		-- panorama : derrière les bases
		for i = -5, 5 do
			seed += 1
			tower(root, i * 44, s * (250 + noise(seed) * 8), 34, 28, 55 + noise(seed + 20) * 85, seed, false)
		end
		-- panorama : au bout de l'avenue
		for i = -5, 5 do
			seed += 1
			tower(root, s * (290 + noise(seed) * 8), i * 44, 28, 36, 60 + noise(seed + 20) * 90, seed, false)
		end
	end
	-- limites invisibles
	for _, w in ipairs({ { 274, 0, 1, 480 }, { -274, 0, 1, 480 }, { 0, 234, 550, 1 }, { 0, -234, 550, 1 } }) do
		part(root, Vector3.new(w[3], 120, w[4]), CFrame.new(w[1], 60, w[2]), DARK, nil, { Transparency = 1, CanQuery = false })
	end

	-- circulation et passants : déplacés par chaque client (voir Main.client)
	local alive = Instance.new("Folder")
	alive.Name = "Vivant"
	for i = 1, 10 do
		local c = car(alive, CFrame.new(-260 + i * 50, 0, 6), Color3.fromHSV(noise(i * 7), 0.65, 0.9), i % 3)
		c:SetAttribute("Route", if i <= 6 then "avenue" elseif i <= 8 then "nord" else "sud")
		c:SetAttribute("Sens", if i % 2 == 0 then 1 else -1)
		c:SetAttribute("Depart", i * 87)
		c:SetAttribute("Vitesse", 20 + noise(i) * 8)
	end
	for i = 1, 10 do
		local m = Instance.new("Model")
		m.Name = "Passant"
		person(m, CFrame.new(), Color3.fromHSV(noise(i * 3), 0.55, 0.9), Color3.fromHSV(noise(i * 5), 0.4, 0.45))
		for _, d in ipairs(m:GetChildren()) do
			local p = d :: Part
			p.CanCollide = false
			p.CanQuery = false
			p.CanTouch = false
		end
		m.PrimaryPart = m:FindFirstChild("Head") :: Part
		m:SetAttribute("Route", "trottoir")
		m:SetAttribute("Cote", if i % 2 == 0 then 1 else -1)
		m:SetAttribute("Sens", if i % 4 < 2 then 1 else -1)
		m:SetAttribute("Depart", i * 61)
		m:SetAttribute("Vitesse", 5 + noise(i) * 3)
		m.Parent = alive
	end
	alive.Parent = root
end

-- Heure du monde selon les secondes écoulées. Renvoie vrai la nuit.
local wasNight: boolean? = nil
function World.setTime(seconds: number): boolean
	local t = seconds % (Config.DAY_TIME + Config.NIGHT_TIME)
	local night = t >= Config.DAY_TIME
	-- jour de 7 h à 19 h, nuit de 19 h à 7 h
	Lighting.ClockTime = if night then (19 + (t - Config.DAY_TIME) / Config.NIGHT_TIME * 12) % 24 else 7 + t / Config.DAY_TIME * 12
	if night ~= wasNight then
		wasNight = night
		Lighting.Ambient = if night then rgb(92, 92, 128) else rgb(120, 118, 130)
		Lighting.OutdoorAmbient = if night then rgb(96, 100, 146) else rgb(140, 138, 150)
	end
	return night
end

-- Mallette perdue, visible de loin
function World.loot(position: Vector3): Model
	local m = Instance.new("Model")
	m.Name = "Mallette"
	local cf = CFrame.new(position + Vector3.new(0, 1.2, 0))
	local case = part(m, Vector3.new(3.4, 2.2, 1), cf, rgb(110, 66, 40), M.Leather, { CanCollide = false })
	part(m, Vector3.new(1.2, 0.3, 0.4), cf * CFrame.new(0, 1.3, 0), rgb(60, 40, 30), nil, { CanCollide = false })
	part(m, Vector3.new(3.5, 0.3, 1.1), cf * CFrame.new(0, 0.3, 0), rgb(255, 206, 70), M.Metal, { CanCollide = false })
	part(m, Vector3.new(1.4, 90, 1.4), cf * CFrame.new(0, 45, 0), rgb(255, 220, 100), M.Neon, { CanCollide = false, CanQuery = false, CastShadow = false, Transparency = 0.6 })
	local g = billboard(case, 5, 14, 2.4, 600)
	g.AlwaysOnTop = true
	billboardText(g, "Title", 0, 1, "💼 Mallette perdue", rgb(255, 220, 100))
	m.Parent = workspace
	return m
end

-- Trottinette fixée sous le joueur
function World.scooter(root: BasePart): Model
	local m = Instance.new("Model")
	m.Name = "Trottinette"
	local cf = root.CFrame
	part(m, Vector3.new(1.1, 0.25, 4.4), cf * CFrame.new(0, -2.75, -0.4), rgb(255, 206, 70), M.Metal)
	part(m, Vector3.new(0.25, 3.8, 0.25), cf * CFrame.new(0, -1, -2.6), rgb(40, 44, 54), M.Metal)
	part(m, Vector3.new(2.2, 0.25, 0.25), cf * CFrame.new(0, 0.9, -2.6), rgb(40, 44, 54), M.Rubber)
	part(m, Vector3.new(0.4, 0.4, 0.2), cf * CFrame.new(0, 0.5, -2.8), rgb(255, 250, 210), M.Neon)
	for _, z in ipairs({ -2.6, 1.6 }) do
		cylinder(m, 0.45, 0.3, cf * CFrame.new(0, -2.75, z) * CFrame.Angles(0, 0, math.rad(90)), rgb(28, 28, 32), M.Rubber)
	end
	for _, d in ipairs(m:GetChildren()) do
		local p = d :: Part
		p.CanCollide, p.CanQuery, p.CanTouch, p.Massless = false, false, false, true
		local weld = Instance.new("WeldConstraint")
		weld.Part0 = root
		weld.Part1 = p
		weld.Parent = p
		p.Anchored = false
	end
	m.Parent = root.Parent
	return m
end

function World.build()
	Lighting.Brightness = 2.4
	World.setTime(0)
	local atmosphere = Instance.new("Atmosphere")
	atmosphere.Density = 0.28
	atmosphere.Color = rgb(255, 226, 196)
	atmosphere.Parent = Lighting

	local root = Instance.new("Folder")
	root.Name = "Carte"
	buildCity(root)

	-- fontaine et pièce géante au centre
	cylinder(root, 12, 1.6, CFrame.new(0, 0.8, 0), rgb(214, 210, 204), M.Marble)
	cylinder(root, 10.8, 0.3, CFrame.new(0, 1.6, 0), rgb(96, 180, 230), M.Glass)
	cylinder(root, 2.4, 6, CFrame.new(0, 3, 0), rgb(214, 210, 204), M.Marble)
	local coin = cylinder(root, 6, 1.4, CFrame.new(0, 12, 0), rgb(255, 200, 60), M.Metal, true)
	coin.Name = "Coin"
	sign(coin, "$", rgb(150, 96, 10), Enum.NormalId.Right)
	sign(coin, "$", rgb(150, 96, 10), Enum.NormalId.Left)

	local spawn = Instance.new("SpawnLocation")
	spawn.Anchored = true
	spawn.Size = Vector3.new(12, 0.6, 6)
	spawn.CFrame = CFrame.new(28, 0.2, 24)
	spawn.Color = rgb(90, 200, 130)
	spawn.Neutral = true
	spawn.Duration = 0
	spawn.Parent = root

	-- 6e bâtiment : changer d'identité (renaissance)
	local cf = Config.facing(Config.AirportSpot)
	local airport = Instance.new("Model")
	airport.Name = "Aeroport"
	part(airport, Vector3.new(20, 12, 12), cf * CFrame.new(0, 6, 8), rgb(222, 232, 242), M.Concrete)
	part(airport, Vector3.new(16, 5, 0.4), cf * CFrame.new(0, 4, 1.9), rgb(130, 200, 236), M.Glass)
	sign(part(airport, Vector3.new(17, 2.6, 0.6), cf * CFrame.new(0, 9.2, 1.5), rgb(34, 60, 110)), "✈ AÉROPORT", rgb(255, 255, 255), Enum.NormalId.Front)
	cylinder(airport, 5, 0.1, cf * CFrame.new(0, 0.14, -5), rgb(130, 200, 255), M.Neon).Transparency = 0.5
	local kiosk = part(airport, Vector3.new(3, 3.4, 1.6), cf * CFrame.new(0, 1.7, -3), rgb(60, 110, 200), M.Metal)
	local gui = billboard(kiosk, 4.2, 11, 2.6, 130)
	billboardText(gui, "Title", 0, 0.5, "🛂 Nouvelle identité", rgb(255, 255, 255))
	billboardText(gui, "Sub", 0.5, 0.5, "Recommence avec un gain bonus", rgb(160, 215, 255))
	local rebirthPrompt = prompt(kiosk, "Changer d'identité", "Réalisme 100 % requis", 1.5, 11)
	-- petit avion sur le toit
	local plane = cf * CFrame.new(0, 15.5, 8) * CFrame.Angles(math.rad(8), math.rad(35), 0)
	cylinder(airport, 1.5, 13, plane, rgb(250, 250, 252), nil, true)
	part(airport, Vector3.new(3, 0.4, 15), plane, rgb(60, 110, 200))
	part(airport, Vector3.new(1.8, 0.3, 6), plane * CFrame.new(-5.6, 0.6, 0), rgb(60, 110, 200))
	part(airport, Vector3.new(2, 3, 0.4), plane * CFrame.new(-5.6, 2, 0), rgb(60, 110, 200))
	cylinder(airport, 0.4, 3, cf * CFrame.new(0, 13, 8), METAL, M.Metal)
	airport.Parent = root

	local buyers = {}
	for i, buyer in ipairs(Config.Buyers) do
		buyers[i] = buildBuyer(root, i, buyer)
	end

	-- contrebandiers aux points de rendez-vous, avec leur camionnette
	local dealers = {}
	for i, spot in ipairs(Config.DealSpots) do
		local dcf = Config.dealFrame(i)
		local m = Instance.new("Model")
		m.Name = "Rendezvous" .. i
		cylinder(m, 4, 0.1, dcf * CFrame.new(0, 0.12, -4), rgb(150, 90, 255), M.Neon).Transparency = 0.55
		local head = person(m, dcf, rgb(36, 36, 46), rgb(26, 28, 36))
		part(m, Vector3.new(1.9, 0.3, 1.9), dcf * CFrame.new(0, 5.2, 0), rgb(24, 24, 30)) -- chapeau
		part(m, Vector3.new(1.3, 0.8, 1.3), dcf * CFrame.new(0, 5.6, 0), rgb(24, 24, 30))
		part(m, Vector3.new(1.35, 0.3, 0.2), dcf * CFrame.new(0, 4.75, -0.65), rgb(10, 10, 14)) -- lunettes
		car(m, dcf * CFrame.new(1, 0, 6) * CFrame.Angles(0, math.rad(90), 0), rgb(44, 40, 60), 1)
		local g = billboard(head, 2.6, 10, 2.2, 80)
		billboardText(g, "Title", 0, 0.5, "🕵️ Contrebandier", rgb(255, 255, 255))
		billboardText(g, "Place", 0.5, 0.5, spot.name, rgb(200, 170, 255))
		m.Parent = root
		dealers[i] = { prompt = prompt(head, "Livrer les billets", spot.name, 0.6, 11), position = (dcf * CFrame.new(0, 0, -4)).Position }
	end

	-- tableau des plus riches, à côté de la fontaine
	local boardCf = CFrame.lookAt(Vector3.new(26, 0, -32), Vector3.new(26, 0, 0))
	local board = part(root, Vector3.new(16, 11, 0.8), boardCf * CFrame.new(0, 7.5, 0), rgb(28, 30, 44))
	for _, x in ipairs({ -7, 7 }) do
		part(root, Vector3.new(0.8, 3, 0.8), boardCf * CFrame.new(x, 1.5, 0), METAL, M.Metal)
	end
	part(root, Vector3.new(17, 0.8, 1.4), boardCf * CFrame.new(0, 13.2, 0), rgb(255, 200, 60), M.Metal)
	local top = sign(board, "", rgb(255, 255, 255), Enum.NormalId.Front)
	top.Name = "Top"
	top.TextScaled = false
	top.TextSize = 24
	top.TextYAlignment = Enum.TextYAlignment.Top
	World.top = top

	local plotFolder = Instance.new("Folder")
	plotFolder.Name = "Entrepots"
	local plots: { Plot } = {}
	for i = 1, World.PLOTS do
		plots[i] = World.makePlot(plotFolder, i)
	end
	plotFolder.Parent = workspace
	root.Parent = workspace
	return plots, buyers, { prompt = rebirthPrompt, position = kiosk.CFrame.Position }, dealers
end

function World.policeCar(): Model
	local model = Instance.new("Model")
	model.Name = "Police"
	local free = { CanCollide = false, CanQuery = false, CanTouch = false }
	local body = part(model, Vector3.new(6, 2, 12), CFrame.new(0, 2, 0), rgb(245, 246, 250), nil, free)
	part(model, Vector3.new(6.1, 0.8, 12.1), CFrame.new(0, 1.7, 0), rgb(36, 74, 170), nil, free)
	part(model, Vector3.new(5.2, 1.8, 6), CFrame.new(0, 3.8, 0.8), rgb(60, 90, 120), M.Glass, free)
	part(model, Vector3.new(4.8, 0.3, 5), CFrame.new(0, 4.8, 0.8), rgb(245, 246, 250), nil, free)
	for i, c in ipairs({ rgb(255, 50, 50), rgb(50, 100, 255) }) do
		local lamp = part(model, Vector3.new(1.8, 0.7, 1), CFrame.new(i * 2 - 3, 5.3, 0.8), c, M.Neon, free)
		lamp.Name = "Gyro" .. i
		local light = Instance.new("PointLight")
		light.Color = c
		light.Range = 26
		light.Brightness = 3
		light.Parent = lamp
	end
	for _, x in ipairs({ -3, 3 }) do
		for _, z in ipairs({ -3.8, 3.8 }) do
			cylinder(model, 1.1, 0.8, CFrame.new(x, 1.1, z), rgb(24, 24, 28), nil, true).CanCollide = false
		end
	end
	model.PrimaryPart = body
	return model
end

return World
