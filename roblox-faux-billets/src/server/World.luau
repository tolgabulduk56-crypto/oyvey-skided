--!strict
-- Construit toute la carte par code : place centrale, clients, entrepôts et machines.
local ReplicatedStorage = game:GetService("ReplicatedStorage")
local Lighting = game:GetService("Lighting")
local Config = require(ReplicatedStorage.Shared.Config)
local Relief = require(script.Parent.Relief)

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
	p.CanTouch = false -- aucun script n'utilise Touched
	-- les petites pièces, le néon et le verre ne projettent pas d'ombre : beaucoup de calcul en moins
	local thin = size.X + size.Y + size.Z - math.max(size.X, size.Y, size.Z) - math.min(size.X, size.Y, size.Z)
	p.CastShadow = thin >= 1 and p.Material ~= M.Neon and p.Material ~= M.Glass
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
	gui.LightInfluence = 0.4
	gui.MaxDistance = 260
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

local function wedge(parent: Instance, size: Vector3, cf: CFrame, color: Color3, material: Enum.Material?, props: Props?): WedgePart
	local w = Instance.new("WedgePart")
	w.Anchored = true
	w.CanTouch = false
	w.Size = size
	w.CFrame = cf
	w.Color = color
	w.Material = material or M.SmoothPlastic
	if props then
		for k, v in pairs(props) do
			(w :: any)[k] = v
		end
	end
	w.Parent = parent
	return w
end

-- Soude un modèle à sa pièce principale : bouger une seule pièce déplace tout
local function rig(m: Model, root: BasePart): Model
	for _, d in ipairs(m:GetDescendants()) do
		if d:IsA("BasePart") and d ~= root then
			local weld = Instance.new("WeldConstraint")
			weld.Part0 = root
			weld.Part1 = d
			weld.Parent = d
			d.CanCollide = false
			d.Massless = true
			d.Anchored = false
		end
	end
	m.PrimaryPart = root
	return m
end

local HAIR = { rgb(60, 42, 32), rgb(30, 28, 30), rgb(150, 96, 50), rgb(214, 170, 90), rgb(120, 60, 40) }
local function roundHead(p: Part, scale: number)
	local mesh = Instance.new("SpecialMesh")
	mesh.MeshType = Enum.MeshType.Head
	mesh.Scale = Vector3.new(scale, scale, scale)
	mesh.Parent = p
end

local function person(parent: Instance, cf: CFrame, shirt: Color3, pants: Color3): Part
	local skin = rgb(245, 205, 160)
	local shoes, dark = rgb(44, 42, 48), shirt:Lerp(rgb(20, 20, 30), 0.25)
	for _, x in ipairs({ -1, 1 }) do
		part(parent, Vector3.new(0.95, 1.7, 0.95), cf * CFrame.new(x * 0.5, 1.15, 0), pants, M.Fabric)
		part(parent, Vector3.new(0.98, 0.35, 1.25), cf * CFrame.new(x * 0.5, 0.18, -0.12), shoes)
		part(parent, Vector3.new(0.9, 1.45, 0.95), cf * CFrame.new(x * 1.48, 3.28, 0), dark, M.Fabric)
		part(parent, Vector3.new(0.82, 0.55, 0.85), cf * CFrame.new(x * 1.48, 2.28, 0), skin)
	end
	part(parent, Vector3.new(2, 2, 1), cf * CFrame.new(0, 3, 0), shirt, M.Fabric, { Name = "Torse" })
	part(parent, Vector3.new(2.04, 0.25, 1.04), cf * CFrame.new(0, 2.08, 0), shoes)
	local head = part(parent, Vector3.new(2, 1, 1), cf * CFrame.new(0, 4.6, 0), skin, nil, { Name = "Head" })
	roundHead(head, 1.25)
	local hair = part(parent, Vector3.new(2, 1, 1), cf * CFrame.new(0, 4.75, 0.11), HAIR[math.floor(shirt.R * 97 + shirt.B * 31) % #HAIR + 1], nil, { Name = "Cheveux" })
	roundHead(hair, 1.29)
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

-- Vitres et réverbères : éteints le jour, allumés la nuit
local isNight = false
local cityWindows: { Part } = {}
local streetLights: { PointLight } = {}
local allPlots: { any } = {}
local function setWindow(p: Part, night: boolean)
	p.Material = if night then M.Neon else M.Glass
	p.Color = if night then rgb(255, 214, 140) else rgb(128, 178, 208)
	p.Reflectance = if night then 0 else 0.12
end
local function window(parent: Instance, size: Vector3, cf: CFrame): Part
	local p = part(parent, size, cf, DARK, M.Glass, { Name = "Vitre", CastShadow = false })
	setWindow(p, isNight)
	return p
end
-- Petits décors sans collision, retirés par le client en mode rapide
local details = Instance.new("Folder")
details.Name = "Details"
local DECOR = { CanCollide = false, CanQuery = false }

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
	-- plinthes et piliers d'angle
	part(m, Vector3.new(half * 2 - 1, 0.9, 0.3), cf * CFrame.new(0, 0.5, back - 0.6), trim, nil, DECOR)
	for _, x in ipairs({ -1, 1 }) do
		part(m, Vector3.new(0.3, 0.9, depth - 1), cf * CFrame.new(x * (half - 0.6), 0.5, mid), trim, nil, DECOR)
		part(m, Vector3.new(1.8, h, 1.8), cf * CFrame.new(x * half, h / 2, back), trim, M.Metal)
		part(m, Vector3.new(1.4, h, 1.4), cf * CFrame.new(x * 11, h / 2, -24), trim, M.Metal)
	end
end

local function lamp(m: Instance, cf: CFrame, size: Vector3, color: Color3, range: number?)
	local l = part(m, size, cf, color, M.Neon)
	if range == 0 then
		return
	end
	local light = Instance.new("PointLight")
	light.Range = range or 34
	light.Brightness = 1.3
	light.Color = color
	light.Parent = l
end

local shells: { (Instance, CFrame, number, number, number) -> () } = {}

-- Toits. Sans collision : le client les efface quand le joueur est dedans et sa caméra au-dessus.
-- Sans ombre non plus : l'intérieur reste clair, que le toit soit affiché ou non.
local ROOF = { CanCollide = false, CastShadow = false }
local function roofOf(m: Instance): Model
	local roof = Instance.new("Model")
	roof.Name = "Toit"
	roof.Parent = m
	return roof
end
-- Toit à deux pentes, avec les pignons qui ferment l'avant et l'arrière
local function gable(m: Instance, cf: CFrame, half: number, h: number, back: number, rise: number, wall: Color3, wallMaterial: Enum.Material, color: Color3, material: Enum.Material): Model
	local roof = roofOf(m)
	local slope = math.atan2(rise, half)
	local length = half / math.cos(slope) + 2.4
	for _, x in ipairs({ -1, 1 }) do
		for _, z in ipairs({ -24, back }) do
			wedge(m, Vector3.new(1, rise, half), cf * CFrame.new(x * half / 2, h + rise / 2, z) * CFrame.Angles(0, math.rad(-90 * x), 0), wall, wallMaterial, { Name = "Mur", CanCollide = false })
		end
		local tilt = cf * CFrame.new(x * (half / 2 + 0.6), h + rise / 2 + 0.4, (back - 24) / 2) * CFrame.Angles(0, 0, -x * slope)
		part(roof, Vector3.new(length, 0.8, back + 27.4), tilt, color, material, ROOF)
		part(roof, Vector3.new(0.6, 0.7, back + 27.6), tilt * CFrame.new(x * length / 2, -0.3, 0), rgb(236, 236, 232), M.Metal, ROOF) -- gouttière
	end
	part(roof, Vector3.new(1.6, 0.6, back + 27.6), cf * CFrame.new(0, h + rise + 0.7, (back - 24) / 2), color:Lerp(rgb(30, 30, 40), 0.3), M.Metal, ROOF)
	return roof
end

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
	-- contreforts et corniche à l'extérieur, pour casser les grands murs
	for _, x in ipairs({ -1, 1 }) do
		for _, z in ipairs({ -10, 8, 26, 44, 62 }) do
			part(m, Vector3.new(1, h, 2), cf * CFrame.new(x * (half + 0.9), h / 2, z), metal:Lerp(rgb(40, 42, 52), 0.55), M.Metal)
		end
		part(m, Vector3.new(0.7, 1.4, back + 22), cf * CFrame.new(x * (half + 0.8), h * 0.62, (back - 24) / 2), accent, nil, DECOR)
		part(m, Vector3.new(0.9, 2.4, back + 22), cf * CFrame.new(x * (half + 0.8), 1.2, (back - 24) / 2), rgb(70, 74, 86), M.Concrete, DECOR)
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
	for _, z in ipairs({ -10, 4, 17 }) do
		lamp(m, cf * CFrame.new(0, h - 0.8, z), Vector3.new(6, 0.3, 0.6), rgb(255, 222, 170), if z == 4 then 40 else 0)
	end
	part(m, Vector3.new(half * 2, 0.6, 0.6), cf * CFrame.new(0, h - 0.3, 4), rgb(96, 84, 78), M.Metal)
	part(m, Vector3.new(22, 0.3, 8), cf * CFrame.new(0, -0.1, -28), rgb(128, 128, 130), M.Concrete)
	local roof = gable(m, cf, half, h, back, 5, rust, M.CorrodedMetal, rgb(112, 104, 104), M.CorrodedMetal)
	cylinder(roof, 0.9, 4, cf * CFrame.new(12, h + 4, 12), METAL, M.Metal).CanCollide = false
	cylinder(roof, 1.4, 0.5, cf * CFrame.new(12, h + 6.2, 12), DARK, M.Metal).CanCollide = false
end

-- Maison : façade claire à pignon, fenêtres, parquet, tapis, jardin
shells[2] = function(m, cf, half, h, back)
	local cream, roof, white = rgb(240, 222, 188), rgb(172, 70, 56), rgb(250, 250, 250)
	walls(m, cf, half, back, h, cream, M.Plaster, rgb(178, 128, 82), M.WoodPlanks, roof)
	for _, x in ipairs({ -1, 1 }) do
		-- fenêtre de façade avec bac à fleurs
		local wx = x * (11 + (half - 11) / 2)
		part(m, Vector3.new(7, 5, 0.4), cf * CFrame.new(wx, 6, -24.6), white)
		window(m, Vector3.new(6, 4, 0.5), cf * CFrame.new(wx, 6, -24.7))
		part(m, Vector3.new(0.3, 4, 0.6), cf * CFrame.new(wx, 6, -24.8), white)
		part(m, Vector3.new(7, 0.9, 1.4), cf * CFrame.new(wx, 3, -25.2), WOOD, M.Wood)
		for i = -2, 2 do
			part(m, Vector3.new(1, 1, 1), cf * CFrame.new(wx + i * 1.3, 3.8, -25.2), if i % 2 == 0 then rgb(240, 90, 120) else rgb(255, 210, 80), nil, { Shape = Enum.PartType.Ball })
		end
		-- fenêtres intérieures sur les côtés
		for _, z in ipairs({ -9, 14 }) do
			part(m, Vector3.new(1.3, 4.4, 5.4), cf * CFrame.new(x * half, 8.6, z), white)
			window(m, Vector3.new(1.5, 3.6, 4.6), cf * CFrame.new(x * half, 8.6, z))
		end
		for i = 0, 3 do -- clôture
			part(m, Vector3.new(0.7, 2.6, 0.4), cf * CFrame.new(x * (18.4 + i * 1.9), 1, -31), white)
		end
		part(m, Vector3.new(7.4, 0.4, 0.3), cf * CFrame.new(x * 21.2, 1.6, -31), white)
	end
	gable(m, cf, half, h, back, 11, cream, M.Plaster, roof, M.ClayRoofTiles)
	cylinder(m, 1.7, 0.3, cf * CFrame.new(0, h + 5.6, -24.6) * CFrame.Angles(0, math.rad(90), 0), rgb(255, 232, 160), M.Neon, true)
	part(m, Vector3.new(4, 9, 4), cf * CFrame.new(half - 4, h + 4, 21), rgb(150, 82, 66), M.Brick)
	part(m, Vector3.new(15, 0.05, 9), cf * CFrame.new(0, 0.12, -17), rgb(150, 50, 70), M.Carpet, { CanCollide = false })
	part(m, Vector3.new(13.6, 0.05, 7.6), cf * CFrame.new(0, 0.15, -17), rgb(232, 196, 130), M.Carpet, { CanCollide = false })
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
			lamp(m, cf * CFrame.new(x, h - 1, z), Vector3.new(8, 0.4, 1.4), rgb(255, 226, 180), if x == 0 then 0 else 44) -- deux lumières par rangée suffisent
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
			window(m, Vector3.new(6, 3.4, 0.5), cf * CFrame.new(x * 28 + i * 7.4, 18, -24.6))
		end
		part(m, Vector3.new(0.5, 0.05, 48), cf * CFrame.new(x * 5, 0.12, 44), rgb(250, 205, 70), nil, { CanCollide = false })
		-- cheminées
		cylinder(m, 1.8, 12, cf * CFrame.new(x * (half - 6), h + 6, back - 2), rgb(120, 72, 62), M.Brick)
	end
	for _, x in ipairs({ -8, 8 }) do
		part(m, Vector3.new(0.5, 0.05, 40), cf * CFrame.new(x, 0.12, -3), rgb(250, 205, 70), nil, { CanCollide = false })
	end
	-- toit d'usine en dents de scie, une verrière par dent
	local roof = roofOf(m)
	local deep = (back + 24) / 5
	for i = 0, 4 do
		local tooth = cf * CFrame.new(0, h + 4.4, -24 + deep * (i + 0.5)) * CFrame.Angles(0, math.pi, 0)
		wedge(roof, Vector3.new(half * 2 + 1.4, 7, deep), tooth, rgb(98, 104, 118), M.Metal, ROOF)
		window(roof, Vector3.new(half * 2 - 4, 4.6, 0.3), tooth * CFrame.new(0, 0.2, deep / 2 + 0.1)).CanCollide = false
		for x = -2, 2 do
			part(roof, Vector3.new(0.6, 5.2, 0.6), tooth * CFrame.new(x * 17, 0.2, deep / 2 + 0.1), trim, M.Metal, ROOF)
		end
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
			lamp(m, cf * CFrame.new(x, h - 1, z), Vector3.new(9, 0.4, 1.2), rgb(180, 225, 255), if x == 0 then 0 else 44) -- deux lumières par rangée suffisent
		end
	end
	-- toit blindé : bord lumineux, piste d'hélicoptère et ventilations
	local roof = roofOf(m)
	local mid = (back - 24) / 2
	part(roof, Vector3.new(half * 2 + 2, 0.9, back + 26), cf * CFrame.new(0, h + 1.4, mid), rgb(36, 40, 56), M.DiamondPlate, ROOF)
	for _, x in ipairs({ -1, 1 }) do
		part(roof, Vector3.new(0.4, 0.4, back + 26), cf * CFrame.new(x * (half + 1), h + 1.9, mid), cyan, M.Neon, ROOF)
		part(roof, Vector3.new(half * 2 + 2, 0.4, 0.4), cf * CFrame.new(0, h + 1.9, mid + x * (back + 26) / 2), cyan, M.Neon, ROOF)
		part(roof, Vector3.new(6, 3, 8), cf * CFrame.new(x * 26, h + 3.3, 48), METAL, M.Metal, ROOF)
		part(roof, Vector3.new(1, 0.1, 9), cf * CFrame.new(x * 2.6, h + 2.05, 10), rgb(245, 245, 250), nil, ROOF)
	end
	cylinder(roof, 13, 0.1, cf * CFrame.new(0, h + 1.9, 10), rgb(250, 205, 70), M.Metal).CanCollide = false
	cylinder(roof, 12, 0.1, cf * CFrame.new(0, h + 1.95, 10), rgb(52, 58, 78), M.Metal).CanCollide = false
	part(roof, Vector3.new(4.4, 0.1, 1), cf * CFrame.new(0, h + 2.05, 10), rgb(245, 245, 250), nil, ROOF)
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
	plot.model:SetAttribute("Niveau", level)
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
			rig(m, body)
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
		rig(m, m:FindFirstChild("Torse") :: Part)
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
	head.CanCollide = false
	rig(m, head)
	head.CFrame = plot.cf * CFrame.new(5.2, 4.7, -36) -- son point de départ, dans la rue
	m.Parent = plot.model
	return m
end

-- way : 0 dehors, 1 devant la presse. leaving : il repart
function World.moveFixer(plot: Plot, m: Model, way: number, leaving: boolean, time: number)
	local walking = way > 0 and way < 1
	local step = if walking then math.abs(math.sin(time * 9)) * 0.25 else 0
	local goal = if plot.stations.presse.level == 0 then -4 else 7
	local z = -36 + way * (goal + 36)
	-- le client glisse vers ce but à chaque image (voir Main.client)
	m:SetAttribute("But", plot.cf * CFrame.new(5.2, 4.7 + step, z) * CFrame.Angles(if way == 1 then -0.12 + math.sin(time * 10) * 0.08 else 0, if leaving then 0 else math.pi, 0))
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
		part(model, Vector3.new(20, h, 12), cf * CFrame.new(0, h / 2, 8), wall, if index <= 2 then M.WoodPlanks else M.Plaster)
		part(model, Vector3.new(21.4, 1, 13.4), cf * CFrame.new(0, h + 0.5, 8), buyer.color, M.Metal)
		part(model, Vector3.new(20.6, 0.5, 12.6), cf * CFrame.new(0, h - 0.6, 8), rgb(245, 242, 234), M.Limestone)
		part(model, Vector3.new(5, 7.2, 0.3), cf * CFrame.new(0, 3.6, 1.95), rgb(245, 242, 234), M.Limestone)
		part(model, Vector3.new(4, 6.6, 0.4), cf * CFrame.new(0, 3.3, 1.8), rgb(60, 48, 44), M.Wood)
		part(details, Vector3.new(0.3, 0.3, 0.3), cf * CFrame.new(1.4, 3.2, 1.5), rgb(255, 206, 90), M.Metal, { Shape = Enum.PartType.Ball, CanCollide = false })
		for _, x in ipairs({ -1, 1 }) do
			part(model, Vector3.new(1.4, h, 0.6), cf * CFrame.new(x * 9.4, h / 2, 1.8), wall:Lerp(rgb(60, 50, 50), 0.25), M.Limestone)
			part(model, Vector3.new(6.2, 1.6, 0.5), cf * CFrame.new(x * 5.9, 0.8, 1.85), wall:Lerp(rgb(60, 50, 50), 0.35), M.Brick)
			part(model, Vector3.new(5.2, 4.2, 0.4), cf * CFrame.new(x * 5.9, 4, 1.95), rgb(245, 242, 234))
			window(model, Vector3.new(4.6, 3.6, 0.4), cf * CFrame.new(x * 5.9, 4, 1.85))
			part(details, Vector3.new(0.2, 3.6, 0.5), cf * CFrame.new(x * 5.9, 4, 1.8), rgb(245, 242, 234), nil, DECOR)
			-- bac à fleurs
			part(model, Vector3.new(3.4, 1, 1.2), cf * CFrame.new(x * 6.2, 0.6, 0.4), rgb(176, 104, 74), M.Brick)
			for i = -1, 1 do
				part(details, Vector3.new(1.3, 1.3, 1.3), cf * CFrame.new(x * 6.2 + i, 1.4, 0.4), if i == 0 then buyer.color else rgb(96, 160, 84), if i == 0 then nil else M.LeafyGrass, { Shape = Enum.PartType.Ball, CanCollide = false })
			end
		end
		for i = -4, 4 do -- store rayé
			part(model, Vector3.new(2.2, 0.3, 3.4), cf * CFrame.new(i * 2.2, 7.2, 0.6) * CFrame.Angles(math.rad(-18), 0, 0), if i % 2 == 0 then buyer.color else rgb(250, 250, 250), M.Fabric)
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

-- Arbre : tronc évasé et feuillage en plusieurs boules, chacun un peu différent
local function tree(root: Instance, x: number, z: number, s: number)
	local r = (math.sin(x * 12.9 + z * 78.2) * 43758.5) % 1
	s *= 0.9 + r * 0.25
	local turn = CFrame.new(x, 0, z) * CFrame.Angles(0, r * 6.28, 0)
	local leaf = rgb(82, 138, 66):Lerp(rgb(140, 170, 74), r)
	cylinder(root, 0.6 * s, 7.4 * s, turn * CFrame.new(0, 3.7 * s, 0), rgb(110, 78, 54), M.Wood)
	cylinder(root, 0.95 * s, 1.2 * s, turn * CFrame.new(0, 0.6 * s, 0), rgb(98, 68, 48), M.Wood)
	local ball = { Shape = Enum.PartType.Ball, CanCollide = false }
	part(root, Vector3.one * 7.4 * s, turn * CFrame.new(0, 9.4 * s, 0), leaf, M.LeafyGrass, ball)
	part(root, Vector3.one * 5 * s, turn * CFrame.new(1, 12.6 * s, 0.6), leaf:Lerp(rgb(200, 220, 120), 0.18), M.LeafyGrass, ball)
	part(details, Vector3.one * 4.8 * s, turn * CFrame.new(-2.7 * s, 8.6 * s, 1.2 * s), leaf:Lerp(rgb(30, 70, 40), 0.18), M.LeafyGrass, ball)
	part(details, Vector3.one * 4.4 * s, turn * CFrame.new(2.6 * s, 8.2 * s, -1.4 * s), leaf:Lerp(rgb(30, 70, 40), 0.1), M.LeafyGrass, ball)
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
	local brick = not glassy and noise(seed + 6) > 0.5
	local glass = if glassy then rgb(120, 176, 210) else rgb(70, 92, 116)
	local body = if glassy then M.Metal elseif brick then M.Brick else M.Concrete
	part(m, Vector3.new(w, h, d), CFrame.new(x, h / 2, z), color, body)
	local floors = if detailed then 6 else 13
	local y = 8
	local k = 0
	while y < h - 3 do
		k += 1
		local band = part(m, Vector3.new(w + 0.3, if glassy then floors * 0.72 else floors * 0.45, d + 0.3), CFrame.new(x, y, z), glass, M.Glass, { CanCollide = false, CastShadow = false, Reflectance = 0.1 })
		-- certains étages s'allument la nuit
		if noise(seed * 3 + k) > 0.6 then
			band:SetAttribute("Jour", glass)
			table.insert(cityWindows, band)
		end
		y += floors
	end
	if detailed then -- montants entre les fenêtres : épais sur la pierre, fins sur le verre
		local n = math.floor(w / if glassy then 9 else 5)
		for i = 0, n do
			part(if glassy then details else m, Vector3.new(if glassy then 0.35 else 0.9, h, d + 0.8), CFrame.new(x - w / 2 + i * w / n, h / 2, z), if glassy then DARK else color, if glassy then M.Metal else body, { CanCollide = false, CastShadow = false })
		end
		part(m, Vector3.new(w + 0.9, 1, d + 0.9), CFrame.new(x, 6.2, z), color:Lerp(rgb(250, 246, 236), 0.4), M.Limestone, { CanCollide = false })
	end
	if h > 85 then -- les plus hauts ont un étage en retrait
		part(m, Vector3.new(w * 0.72, 14, d * 0.72), CFrame.new(x, h + 7, z), color, body)
		part(m, Vector3.new(w * 0.72 + 0.3, 6, d * 0.72 + 0.3), CFrame.new(x, h + 7.5, z), glass, M.Glass, { CanCollide = false })
		part(m, Vector3.new(w * 0.72 + 1, 1, d * 0.72 + 1), CFrame.new(x, h + 14.4, z), color:Lerp(rgb(30, 30, 40), 0.35), M.Concrete)
	end
	part(m, Vector3.new(w + 1.2, 1.4, d + 1.2), CFrame.new(x, h + 0.7, z), color:Lerp(rgb(30, 30, 40), 0.35), M.Concrete)
	local roof = math.floor(noise(seed + 2) * 4)
	if h > 85 then
		h += 14
	end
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
		table.insert(cityWindows, window(m, Vector3.new(w - 3, 4.6, d + 1), CFrame.new(x, 2.9, z)))
		part(m, Vector3.new(w + 0.6, 0.9, d + 1.3), CFrame.new(x, 0.45, z), DARK, M.Granite)
		local shop = false
		for _, other in ipairs(Config.Shops) do
			shop = shop or (math.abs(other.pos.X - x) < 10 and other.pos.Z * z > 0)
		end
		if not shop then -- un magasin a déjà son propre store
			part(m, Vector3.new(w + 1, 0.6, d + 4), CFrame.new(x, 5.4, z), TOWER_COLORS[math.floor(noise(seed + 7) * #TOWER_COLORS) + 1], M.Fabric)
		end
		if noise(seed + 9) > 0.45 then
			local side = if z > 0 then 1 else -1
			local board = part(m, Vector3.new(w * 0.8, 6, 0.6), CFrame.lookAt(Vector3.new(x, h * 0.62, z + side * (d / 2 + 0.9)), Vector3.new(x, h * 0.62, z + side * 100)), rgb(26, 28, 44))
			sign(board, ADS[math.floor(noise(seed + 4) * #ADS) + 1], Color3.fromHSV(noise(seed + 5), 0.5, 1), Enum.NormalId.Front)
		end
	end
	if not detailed then -- panorama lointain : pas d'ombres à calculer
		for _, d in ipairs(m:GetChildren()) do
			(d :: Part).CastShadow = false
		end
	end
	m.Parent = root
end

local function car(parent: Instance, cf: CFrame, color: Color3, kind: number): Model
	local m = Instance.new("Model")
	m.Name = "Voiture"
	local free = { CanCollide = false, CanQuery = false, CanTouch = false }
	local shiny = { CanCollide = false, CanQuery = false, Reflectance = 0.12 }
	local body = part(m, Vector3.new(5, 1.4, 10.8), cf * CFrame.new(0, 1.7, 0), color, nil, shiny)
	local glass = rgb(44, 62, 78)
	local back = CFrame.Angles(0, math.pi, 0)
	if kind == 1 then -- camionnette
		part(m, Vector3.new(4.9, 3.4, 7.2), cf * CFrame.new(0, 4, 1.7), rgb(244, 244, 248), nil, shiny)
		part(m, Vector3.new(4.95, 0.5, 7.25), cf * CFrame.new(0, 3.4, 1.7), color, nil, free)
		wedge(m, Vector3.new(4.6, 2.3, 2.4), cf * CFrame.new(0, 3.5, -3.1), glass, M.Glass, free)
	else
		part(m, Vector3.new(4.3, 1.5, 3), cf * CFrame.new(0, 3.1, 0.9), glass, M.Glass, free)
		wedge(m, Vector3.new(4.3, 1.5, 2), cf * CFrame.new(0, 3.1, -1.6), glass, M.Glass, free)
		wedge(m, Vector3.new(4.3, 1.5, 1.5), cf * CFrame.new(0, 3.1, 3.15) * back, glass, M.Glass, free)
		part(m, Vector3.new(4.2, 0.25, 3.3), cf * CFrame.new(0, 3.9, 0.9), color, nil, shiny)
		part(m, Vector3.new(4.4, 1.5, 0.3), cf * CFrame.new(0, 3.1, 0.9), color, nil, free)
		if kind == 2 then
			part(m, Vector3.new(2.2, 0.7, 0.9), cf * CFrame.new(0, 4.35, 0.9), rgb(255, 214, 70), M.Neon, free)
		end
	end
	for _, z in ipairs({ -3.4, 3.4 }) do
		cylinder(m, 1, 5.2, cf * CFrame.new(0, 1, z), rgb(26, 26, 30), M.Rubber, true).CanCollide = false
		cylinder(m, 0.55, 5.3, cf * CFrame.new(0, 1, z), rgb(190, 194, 204), M.Metal, true).CanCollide = false
	end
	for _, z in ipairs({ -1, 1 }) do -- pare-chocs et phares
		part(m, Vector3.new(5.1, 0.5, 0.5), cf * CFrame.new(0, 1.15, z * 5.4), DARK, nil, free)
		for _, x in ipairs({ -1.8, 1.8 }) do
			part(m, Vector3.new(1.1, 0.45, 0.2), cf * CFrame.new(x, 1.95, z * 5.38), if z < 0 then rgb(255, 246, 205) else rgb(230, 50, 50), M.Neon, free)
		end
	end
	part(m, Vector3.new(2, 0.4, 0.15), cf * CFrame.new(0, 1.9, -5.4), DARK, M.Metal, free)
	m.PrimaryPart = body
	m.Parent = parent
	return m
end

local function lampPost(root: Instance, x: number, z: number, toward: number)
	cylinder(root, 0.3, 13, CFrame.new(x, 6.5, z), DARK, M.Metal)
	cylinder(details, 0.55, 1.6, CFrame.new(x, 0.8, z), DARK, M.Metal).CanCollide = false
	part(root, Vector3.new(0.4, 0.4, 5), CFrame.new(x, 13, z + toward * 2.3), DARK, M.Metal)
	local bulb = part(root, Vector3.new(1.1, 0.4, 2.4), CFrame.new(x, 12.7, z + toward * 4), rgb(255, 236, 180), M.Neon)
	local light = Instance.new("PointLight")
	light.Color = rgb(255, 214, 150)
	light.Range = 30
	light.Brightness = 1.6
	light.Enabled = isNight
	table.insert(streetLights, light)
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
		wedge(root, Vector3.new(32, 9, 14.5), cf * CFrame.new(0, 18.5, z * 7.25) * CFrame.Angles(0, if z == 1 then math.pi else 0, 0), rgb(120, 66, 60), M.RoofShingles)
	end
	part(root, Vector3.new(4, 7.4, 0.4), cf * CFrame.new(0, 3.7, -13.1), rgb(90, 60, 44), M.Wood)
	for _, x in ipairs({ -9, 9 }) do
		part(root, Vector3.new(6, 5, 0.3), cf * CFrame.new(x, 7.4, -13.1), rgb(250, 250, 250))
		table.insert(cityWindows, window(root, Vector3.new(5, 4, 0.5), cf * CFrame.new(x, 7.4, -13.1)))
		part(details, Vector3.new(0.25, 4, 0.7), cf * CFrame.new(x, 7.4, -13.1), rgb(250, 250, 250), nil, DECOR)
		part(details, Vector3.new(6.4, 0.4, 1), cf * CFrame.new(x, 4.8, -13.3), rgb(250, 250, 250), nil, DECOR)
	end
	part(root, Vector3.new(4.6, 0.1, 13), cf * CFrame.new(0, 0.06, -20), rgb(190, 186, 178), M.Concrete)
end

-- Arbres légers de la forêt : un tronc et une boule, ou un sapin étiré
local function forestTree(root: Instance, x: number, z: number, r: number)
	local y = Relief.height(x, z) - 0.5
	local s = 0.8 + r * 0.7
	local cf = CFrame.new(x, y, z) * CFrame.Angles(0, r * 6.28, 0)
	local light = { CanCollide = false, CanQuery = false, CastShadow = false }
	if r > 0.45 then
		cylinder(root, 0.6 * s, 4 * s, cf * CFrame.new(0, 2 * s, 0), rgb(92, 66, 48), M.Wood).CastShadow = false
		for i = 0, 1 do
			local cone = part(root, Vector3.new(7 - i * 2.2, 11, 7 - i * 2.2) * s, cf * CFrame.new(0, (7.5 + i * 5) * s, 0), rgb(50, 98, 62):Lerp(rgb(84, 128, 70), r * i), M.LeafyGrass, light)
			local mesh = Instance.new("SpecialMesh")
			mesh.MeshType = Enum.MeshType.Sphere
			mesh.Parent = cone
		end
	else
		cylinder(root, 0.6 * s, 6 * s, cf * CFrame.new(0, 3 * s, 0), rgb(104, 76, 54), M.Wood).CastShadow = false
		part(root, Vector3.one * 8.4 * s, cf * CFrame.new(0, 8.6 * s, 0), rgb(78, 132, 62):Lerp(rgb(150, 164, 70), r * 1.6), M.LeafyGrass, light).Shape = Enum.PartType.Ball
	end
end

-- Hors de la ville : routes, pont, village, lotissement, ferme, ponton et forêts
local function buildValley(root: Instance)
	local asphalt, line = rgb(66, 69, 80), rgb(244, 240, 224)
	local paint = { CanCollide = false, CanQuery = false, CastShadow = false }
	local roads = Instance.new("Folder")
	roads.Name = "Routes"
	for r in ipairs(Config.Roads) do
		local path = Config.roadPath(r, 14)
		for i = 1, #path - 1 do
			local a, b = path[i], path[i + 1]
			local mid = CFrame.lookAt((a + b) / 2, b)
			local long = (b - a).Magnitude
			-- légers décalages : deux morceaux qui se chevauchent ne scintillent pas
			part(roads, Vector3.new(16, 1, long + 2.4), mid * CFrame.new(0, -0.46 - (i % 2) * 0.012 - r * 0.003, 0), asphalt, M.Asphalt, { CastShadow = false })
			if i % 2 == 0 and long > 10 then
				part(details, Vector3.new(0.6, 0.05, 6), mid * CFrame.new(0, 0.07, 0), line, nil, paint)
			end
		end
	end
	roads.Parent = root

	-- pont sur la rivière
	for _, s in ipairs({ -1, 1 }) do
		part(root, Vector3.new(62, 0.6, 0.8), CFrame.new(Config.RIVER_X, 3, s * 8.6), rgb(226, 222, 214), M.Limestone)
		part(root, Vector3.new(62, 1.6, 1.2), CFrame.new(Config.RIVER_X, -0.7, s * 8.4), rgb(190, 186, 180), M.Concrete)
		for i = -5, 5 do
			part(details, Vector3.new(0.6, 2.8, 0.6), CFrame.new(Config.RIVER_X + i * 6, 1.5, s * 8.6), rgb(226, 222, 214), M.Limestone, DECOR)
		end
		for _, x in ipairs({ -12, 12 }) do
			cylinder(root, 1.6, 12, CFrame.new(Config.RIVER_X + x, -6.6, s * 6), rgb(170, 168, 164), M.Concrete)
		end
	end

	-- vieux village
	for i, spot in ipairs({ { -541, -36 }, { -541, 36 }, { -459, -36 }, { -459, 36 } }) do
		tower(root, spot[1], spot[2], 38, 26, 17 + i * 2.5, 300 + i * 7, false)
	end
	for i, spot in ipairs({ { -542, -80 }, { -542, 80 }, { -458, -80 }, { -458, 80 } }) do
		neighbour(root, CFrame.lookAt(Vector3.new(spot[1], 0, spot[2]), Vector3.new(-500, 0, spot[2])), Color3.fromHSV(noise(i * 11), 0.35, 0.92))
	end
	for _, z in ipairs({ -60, 60 }) do
		lampPost(root, -500 + z / 6, z, 0)
	end
	-- lotissement en cercle
	local center = Vector3.new(60, 0, 420)
	for i = 1, 11 do
		local a = math.rad(i * 30)
		neighbour(root, CFrame.lookAt(center + Vector3.new(math.cos(a), 0, math.sin(a)) * 97, center), Color3.fromHSV(noise(i * 13), 0.32, 0.95))
		if i % 3 == 1 then
			local b = a + math.rad(15)
			lampPost(root, center.X + math.cos(b) * 74, center.Z + math.sin(b) * 74, 0)
		end
	end
	for i = 1, 5 do
		local a = i * 1.26 + 0.2
		local p = center + Vector3.new(math.cos(a), 0, math.sin(a)) * 36
		if math.abs((p.X - 60) + (p.Z - 420)) > 20 then
			tree(root, p.X, p.Z, 0.9)
		end
	end
	-- ferme : grange, silo, bottes de foin et clôture des champs
	neighbour(root, CFrame.lookAt(Vector3.new(312, 0, -395), Vector3.new(262, 0, -395)), rgb(176, 62, 52))
	cylinder(root, 6, 26, CFrame.new(318, 13, -422), rgb(206, 210, 216), M.Metal)
	part(root, Vector3.new(12, 12, 12), CFrame.new(318, 26, -422), rgb(150, 156, 166), M.Metal, { Shape = Enum.PartType.Ball })
	for i = 0, 4 do
		cylinder(root, 2, 3, CFrame.new(292 + i * 4.4, 2, -352 + (i % 2) * 3), rgb(222, 190, 96), M.Fabric, true)
	end
	for _, z in ipairs({ -452, -338 }) do
		part(root, Vector3.new(124, 0.4, 0.4), CFrame.new(192, 2, z), WOOD, M.Wood)
		for x = 132, 252, 12 do
			part(details, Vector3.new(0.6, 3, 0.6), CFrame.new(x, 1.2, z), WOOD, M.Wood, DECOR)
		end
	end
	-- ponton et barque
	part(root, Vector3.new(44, 0.6, 7), CFrame.new(-350, 0.1, -330), WOOD, M.WoodPlanks)
	for x = -368, -344, 8 do
		for _, z in ipairs({ -333, -327 }) do
			cylinder(root, 0.4, 10, CFrame.new(x, -3.4, z), rgb(104, 72, 48), M.Wood)
		end
	end
	part(root, Vector3.new(9, 1.6, 4), CFrame.new(-366, -1.9, -320), rgb(190, 70, 56), M.Wood)
	part(root, Vector3.new(7.6, 0.3, 3), CFrame.new(-366, -1, -320), rgb(230, 206, 160), M.WoodPlanks)
	wedge(root, Vector3.new(4, 1.6, 3), CFrame.new(-372, -1.9, -320) * CFrame.Angles(0, math.rad(90), 0), rgb(190, 70, 56), M.Wood)

	-- forêts, en bosquets ; un arbre sur deux disparaît en mode rapide
	local count = 0
	for i = 1, 6000 do
		if count >= 420 then
			break
		end
		local x, z = noise(i * 1.7) * 1300 - 650, noise(i * 2.3 + 5) * 1220 - 610
		if math.noise(x / 110, z / 110, 30.5) > 0.14 and Relief.edge(x, z) < 0.95 and Relief.free(x, z) then
			count += 1
			forestTree(if count % 2 == 0 then details else root, x, z, noise(i * 3.1))
		end
	end
	-- bout du monde, sur les pentes
	for _, w in ipairs({ { 715, 0, 1, 1360 }, { -715, 0, 1, 1360 }, { 0, 675, 1432, 1 }, { 0, -675, 1432, 1 } }) do
		part(root, Vector3.new(w[3], 500, w[4]), CFrame.new(w[1], 200, w[2]), DARK, nil, { Transparency = 1, CanQuery = false, CastShadow = false })
	end
end

local function buildCity(root: Instance)
	local asphalt, line = rgb(66, 69, 80), rgb(244, 240, 224)
	local paint = { CanCollide = false, CanQuery = false, CastShadow = false }
	-- sols superposés, chacun un peu plus haut que le précédent
	part(root, Vector3.new(562, 4, 462), CFrame.new(0, -2.1, 0), rgb(104, 152, 74), M.Grass, { Name = "Ground" })
	part(root, Vector3.new(560, 0.5, 208), CFrame.new(0, -0.25, 0), rgb(186, 184, 182), M.Pavement)
	for _, s in ipairs({ -1, 1 }) do
		part(root, Vector3.new(560, 0.5, 126), CFrame.new(0, -0.26, s * 167), rgb(104, 152, 74), M.Grass)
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
	-- bordures de trottoir, interrompues aux carrefours
	local curb = rgb(206, 204, 200)
	for _, s in ipairs({ -1, 1 }) do
		for _, seg in ipairs({ { -270, -143 }, { -127, -53 }, { -37, 37 }, { 53, 127 }, { 143, 270 } }) do
			local size, mid = Vector3.new(seg[2] - seg[1], 0.3, 0.6), (seg[1] + seg[2]) / 2
			if mid ~= 0 then
				part(details, size, CFrame.new(mid, 0.05, s * 12.3), curb, M.Concrete, DECOR)
			end
			part(details, size, CFrame.new(mid, 0.05, s * 79.7), curb, M.Concrete, DECOR)
		end
		part(details, Vector3.new(540, 0.3, 0.6), CFrame.new(0, 0.05, s * 100.3), curb, M.Concrete, DECOR)
	end
	-- rond-point autour de la fontaine
	cylinder(root, 25, 0.4, CFrame.new(0, -0.12, 0), asphalt, M.Asphalt)
	cylinder(root, 14, 0.5, CFrame.new(0, 0, 0), rgb(214, 206, 194), M.Cobblestone)

	-- mobilier urbain
	for _, s in ipairs({ -1, 1 }) do
		for i, x in ipairs({ -210, -165, -115, -65, -26, 65, 115, 165, 210 }) do
			local shop = math.abs(x) == 165 and not (x < 0 and s < 0) -- place des magasins
			lampPost(root, if shop then x + 16 else x, s * 14, -s)
			if math.abs(x) ~= 26 and not shop then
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
			part(root, Vector3.new(2, 2.4, 92), CFrame.new(x, 1.2, s * 169), rgb(74, 128, 66), M.LeafyGrass) -- haie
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
	end

	-- circulation et passants : déplacés par chaque client (voir Main.client)
	local alive = Instance.new("Folder")
	alive.Name = "Vivant"
	for i = 1, 13 do
		local c = car(alive, CFrame.new(-260 + i * 40, 0, 6), Color3.fromHSV(noise(i * 7), 0.65, 0.9), i % 3)
		rig(c, c.PrimaryPart :: Part)
		-- l'avenue de bout en bout, ou la grande boucle de la vallée
		c:SetAttribute("Route", if i <= 8 then "avenue" else "boucle")
		c:SetAttribute("Sens", if i % 2 == 0 then 1 else -1)
		c:SetAttribute("Depart", if i <= 8 then i * 127 else i * 760)
		c:SetAttribute("Vitesse", if i <= 8 then 20 + noise(i) * 8 else 32 + noise(i) * 8)
	end
	for i = 1, 10 do
		local m = Instance.new("Model")
		m.Name = "Passant"
		person(m, CFrame.new(), Color3.fromHSV(noise(i * 3), 0.55, 0.9), Color3.fromHSV(noise(i * 5), 0.4, 0.45))
		for _, d in ipairs(m:GetChildren()) do
			local p = d :: Part
			p.CanCollide = false
			p.CanQuery = false
		end
		rig(m, m:FindFirstChild("Head") :: Part)
		m:SetAttribute("Route", "trottoir")
		m:SetAttribute("Cote", if i % 2 == 0 then 1 else -1)
		m:SetAttribute("Sens", if i % 4 < 2 then 1 else -1)
		m:SetAttribute("Depart", i * 61)
		m:SetAttribute("Vitesse", 5 + noise(i) * 3)
		m.Parent = alive
	end
	alive.Parent = root
	details.Parent = root
end

-- Lumière du jour et de la nuit, avec un fondu à l'aube et au crépuscule
local FADE = 25 -- secondes
local grade = Instance.new("ColorCorrectionEffect")
local shownDark = -1
local function setLight(dark: number)
	if dark == shownDark then
		return
	end
	shownDark = dark
	Lighting.Ambient = rgb(84, 84, 98):Lerp(rgb(66, 68, 104), dark)
	Lighting.OutdoorAmbient = rgb(136, 138, 152):Lerp(rgb(82, 90, 138), dark)
	Lighting.Brightness = 2.7 - dark * 1.5
	Lighting.ExposureCompensation = 0.1 + dark * 0.15
	grade.TintColor = rgb(255, 250, 242):Lerp(rgb(222, 230, 255), dark)
end

-- Heure du monde selon les secondes écoulées. Renvoie vrai la nuit.
function World.setTime(seconds: number): boolean
	local t = seconds % (Config.DAY_TIME + Config.NIGHT_TIME)
	local night = t >= Config.DAY_TIME
	-- jour de 7 h à 19 h, nuit de 19 h à 7 h
	Lighting.ClockTime = if night then (19 + (t - Config.DAY_TIME) / Config.NIGHT_TIME * 12) % 24 else 7 + t / Config.DAY_TIME * 12
	setLight(if night then math.min(1, (t - Config.DAY_TIME) / FADE) else math.max(0, 1 - t / FADE))
	if night ~= isNight then
		isNight = night
		for _, light in ipairs(streetLights) do
			light.Enabled = night
		end
		for _, p in ipairs(cityWindows) do
			setWindow(p, night)
			local day = p:GetAttribute("Jour")
			if day and not night then
				p.Color = day
			end
		end
		for _, plot in ipairs(allPlots) do
			for _, d in ipairs(plot.shell:GetDescendants()) do
				if d.Name == "Vitre" then
					setWindow(d :: Part, night)
				end
			end
		end
	end
	return night
end

local function effect(class: string, props: Props)
	local e = Instance.new(class) :: any
	for k, v in pairs(props) do
		e[k] = v
	end
	e.Parent = Lighting
end

-- Commerces : façade colorée, store rayé, comptoir avec la caisse
World.fronts = {} :: { [string]: ProximityPrompt }
local function buildFronts(root: Instance)
	for _, f in ipairs(Config.Fronts) do
		local info = Config.Counters[f.id]
		local m = Instance.new("Model")
		m.Name = "Commerce_" .. f.id
		local cf = CFrame.lookAt(f.pos, f.look) -- la façade regarde vers -Z
		local cream, pale = rgb(244, 236, 220), f.color:Lerp(rgb(255, 255, 255), 0.75)
		local hotel, wash = f.id == "hotel", f.id == "lavage"
		local w, h, d = if hotel then 40 else 26, if hotel then 30 else 11, if hotel then 18 else 14
		part(m, Vector3.new(w + 6, 0.4, d + 16), cf * CFrame.new(0, 0, -3), rgb(196, 192, 184), M.Concrete, { CastShadow = false })
		if wash then -- tunnel ouvert, avec ses rouleaux
			for _, x in ipairs({ -12.4, 2.4, 12.4 }) do
				part(m, Vector3.new(1.2, h, d), cf * CFrame.new(x, h / 2, 0), pale, M.SmoothPlastic)
			end
			part(m, Vector3.new(9, h, d - 1), cf * CFrame.new(7.4, h / 2, 0.5), cream, M.SmoothPlastic)
			for i, x in ipairs({ -10.4, 0.4 }) do
				for _, z in ipairs({ -3, 3 }) do
					cylinder(m, 1.1, 8, cf * CFrame.new(x, 4.2, z), if i == 1 then rgb(60, 130, 240) else rgb(240, 80, 90), M.Fabric)
				end
			end
			cylinder(m, 1, 9, cf * CFrame.new(-5, 9, 0) * CFrame.Angles(0, math.rad(90), 0), rgb(255, 210, 70), M.Fabric, true)
		else
			part(m, Vector3.new(w, h, d), cf * CFrame.new(0, h / 2, 0), cream, if f.id == "marche" then M.WoodPlanks else M.SmoothPlastic)
			part(m, Vector3.new(4, 7, 0.3), cf * CFrame.new(0, 3.7, -d / 2 - 0.1), f.color, M.Wood)
			for _, x in ipairs({ -w / 2 + 6, w / 2 - 6 }) do
				window(m, Vector3.new(7, 4.5, 0.3), cf * CFrame.new(x, 4.6, -d / 2 - 0.1))
			end
		end
		if hotel then
			for floor = 1, 2 do
				for i = -2, 2 do
					window(m, Vector3.new(4.4, 4.4, 0.3), cf * CFrame.new(i * 7.4, 7 + floor * 8, -d / 2 - 0.1))
					part(m, Vector3.new(5.6, 0.4, 2), cf * CFrame.new(i * 7.4, 4.4 + floor * 8, -d / 2 - 1), pale)
				end
			end
		end
		part(m, Vector3.new(w + 2, 1, d + 2), cf * CFrame.new(0, h + 0.5, 0), f.color:Lerp(rgb(30, 30, 40), 0.35), M.Slate)
		for i = 0, 7 do -- store rayé
			local x = -w / 2 + (i + 0.5) * w / 8
			part(m, Vector3.new(w / 8, 0.3, 4), cf * CFrame.new(x, 8.4, -d / 2 - 1.9) * CFrame.Angles(math.rad(-18), 0, 0), if i % 2 == 0 then f.color else rgb(255, 255, 255), M.Fabric)
		end
		sign(part(m, Vector3.new(math.min(w, 26), 4, 0.8), cf * CFrame.new(0, h + 3, -d / 2 + 0.6), f.color), `{info.icon} {string.upper(info.title)}`, rgb(255, 255, 255), Enum.NormalId.Front)
		-- comptoir
		local desk = part(m, Vector3.new(5, 3, 2), cf * CFrame.new(-w / 2 + 6, 1.6, -d / 2 - 6), WOOD, M.Wood)
		part(m, Vector3.new(2, 1.3, 1.4), cf * CFrame.new(-w / 2 + 6, 3.7, -d / 2 - 6), rgb(60, 64, 76), M.Metal)
		part(m, Vector3.new(1.4, 0.6, 0.1), cf * CFrame.new(-w / 2 + 6, 3.8, -d / 2 - 6.75), rgb(130, 240, 150), M.Neon)
		if f.id == "marche" then
			for i, c in ipairs({ rgb(240, 130, 40), rgb(210, 50, 50), rgb(120, 190, 70) }) do
				part(m, Vector3.new(3, 1.6, 3), cf * CFrame.new(i * 3.8, 1, -d / 2 - 5), WOOD, M.WoodPlanks)
				for k = -1, 1 do
					part(m, Vector3.new(1.1, 1.1, 1.1), cf * CFrame.new(i * 3.8 + k * 0.9, 2.1, -d / 2 - 5 + (k % 2) * 0.7), c, nil, { Shape = Enum.PartType.Ball })
				end
			end
		elseif f.id == "pizzeria" then
			for _, x in ipairs({ 3, 9 }) do
				cylinder(m, 1.7, 0.3, cf * CFrame.new(x, 2.8, -d / 2 - 6), rgb(255, 255, 255))
				cylinder(m, 0.25, 2.6, cf * CFrame.new(x, 1.4, -d / 2 - 6), DARK, M.Metal)
			end
		end
		World.fronts[f.id] = prompt(desk, "Relever la caisse", info.title, 0.3, 12)
		m.Parent = root
	end
end

-- Accessoires posés sur une tête : cf est le centre de la tête, regard vers -Z
local function hat(m: Instance, id: string, cf: CFrame)
	local plain = { CanCollide = false, CanQuery = false }
	if id == "casquette" then
		cylinder(m, 0.72, 0.55, cf * CFrame.new(0, 0.62, 0), rgb(220, 50, 60), M.Fabric)
		part(m, Vector3.new(1.2, 0.14, 0.9), cf * CFrame.new(0, 0.42, -0.95), rgb(190, 36, 46), M.Fabric, plain)
	elseif id == "lunettes" then
		for _, x in ipairs({ -0.3, 0.3 }) do
			part(m, Vector3.new(0.5, 0.32, 0.1), cf * CFrame.new(x, 0.14, -0.66), rgb(14, 14, 20), M.Glass, plain)
			part(m, Vector3.new(0.08, 0.1, 0.8), cf * CFrame.new(x * 2.1, 0.2, -0.28), rgb(14, 14, 20), nil, plain)
		end
		part(m, Vector3.new(0.2, 0.08, 0.1), cf * CFrame.new(0, 0.2, -0.66), rgb(14, 14, 20), nil, plain)
	else
		cylinder(m, 1.05, 0.14, cf * CFrame.new(0, 0.5, 0), rgb(24, 24, 30), M.Fabric)
		cylinder(m, 0.68, 1.3, cf * CFrame.new(0, 1.2, 0), rgb(24, 24, 30), M.Fabric)
		cylinder(m, 0.7, 0.25, cf * CFrame.new(0, 0.72, 0), rgb(200, 50, 60), M.Fabric)
	end
end
-- Habille un joueur ; clothes[id] == 2 : porté
function World.dress(character: Model, clothes: { [string]: number })
	local old = character:FindFirstChild("Tenue")
	if old then
		old:Destroy()
	end
	local head = character:FindFirstChild("Head") :: BasePart?
	if not head then
		return
	end
	local m = Instance.new("Model")
	m.Name = "Tenue"
	for id, worn in pairs(clothes) do
		if worn == 2 then
			hat(m, id, head.CFrame * CFrame.new(0, if id == "chapeau" and clothes.casquette == 2 then 0.35 else 0, 0))
		end
	end
	for _, d in ipairs(m:GetDescendants()) do
		if d:IsA("BasePart") then
			d.CanCollide, d.CanQuery, d.CanTouch, d.Massless = false, false, false, true
			local weld = Instance.new("WeldConstraint")
			weld.Part0 = head
			weld.Part1 = d
			weld.Parent = d
			d.Anchored = false
		end
	end
	m.Parent = character
end

-- Magasins au pied des immeubles : comptoir, vendeur, store et bulle qui annonce le contrôle
World.shops = {} :: { ProximityPrompt }
World.fountain = nil :: ProximityPrompt?
local shopSigns: { TextLabel } = {}
local shownChecks: { number } = {}
function World.showChecks(now: number)
	for i, text in ipairs(shopSigns) do
		local check = Config.checkOf(i, now)
		if shownChecks[i] ~= check then
			shownChecks[i] = check
			text.Text = `{Config.Checks[check].icon} {Config.Checks[check].name}`
		end
	end
end
local function buildShops(root: Instance)
	for i, shop in ipairs(Config.Shops) do
		local cf = Config.facing(shop.pos)
		local m = Instance.new("Model")
		m.Name = "Magasin" .. i
		-- façade collée à l'immeuble, 5 studs derrière le comptoir
		part(m, Vector3.new(24, 9.5, 2), cf * CFrame.new(0, 4.75, 4.4), rgb(244, 238, 226), M.SmoothPlastic)
		for _, x in ipairs({ -8, 8 }) do
			window(m, Vector3.new(6.4, 5.6, 0.3), cf * CFrame.new(x, 4.4, 3.35))
		end
		part(m, Vector3.new(4.4, 7.4, 0.3), cf * CFrame.new(0, 3.9, 3.35), shop.color:Lerp(rgb(20, 20, 30), 0.3), M.Wood)
		sign(part(m, Vector3.new(24, 3.4, 1.6), cf * CFrame.new(0, 11.2, 4), shop.color), `{shop.icon} {string.upper(shop.name)}`, rgb(255, 255, 255), Enum.NormalId.Front)
		for k = 0, 7 do
			part(m, Vector3.new(3, 0.3, 4.6), cf * CFrame.new(-10.5 + k * 3, 9, 1.4) * CFrame.Angles(math.rad(-14), 0, 0), if k % 2 == 0 then shop.color else rgb(255, 255, 255), M.Fabric)
		end
		local desk = part(m, Vector3.new(10, 3, 1.8), cf * CFrame.new(0, 1.5, 0), WOOD, M.Wood)
		part(m, Vector3.new(10.6, 0.3, 2.3), cf * CFrame.new(0, 3.1, 0), rgb(240, 236, 226), M.Marble)
		part(m, Vector3.new(1.8, 1.2, 1.2), cf * CFrame.new(4, 3.8, 0), rgb(50, 54, 66), M.Metal)
		part(m, Vector3.new(1.3, 0.6, 0.1), cf * CFrame.new(4, 3.9, 0.65), rgb(130, 240, 150), M.Neon)
		for k, item in ipairs(shop.items) do -- échantillons sur le comptoir
			local at = cf * CFrame.new(-5.8 + k * 1.6, 3.85, 0)
			if item.wear then
				hat(m, item.id, at * CFrame.new(0, -0.35, 0))
			else
				sign(part(m, Vector3.new(1.2, 1.2, 1.2), at, shop.color:Lerp(rgb(255, 255, 255), 0.35)), item.icon, rgb(255, 255, 255), Enum.NormalId.Front)
			end
		end
		local head = person(m, cf * CFrame.new(1.3, 0, 2.1), shop.color, rgb(50, 54, 70))
		if i == 2 then
			hat(m, "chapeau", head.CFrame)
		end
		local g = billboard(head, 2.8, 11, 2.6, 90)
		billboardText(g, "Title", 0, 0.5, `{shop.icon} {shop.clerk}`, rgb(255, 255, 255))
		shopSigns[i] = billboardText(g, "Controle", 0.5, 0.5, "", rgb(255, 214, 120))
		World.shops[i] = prompt(desk, "Acheter", shop.name, 0, 12)
		m.Parent = root
	end
	-- panneau de la fontaine, invisible : on lance depuis n'importe quel côté du bassin
	local basin = part(root, Vector3.new(1, 1, 1), CFrame.new(0, 3, 0), rgb(255, 255, 255), nil, { Name = "Fontaine", Transparency = 1, CanCollide = false, CanQuery = false })
	World.fountain = prompt(basin, "Lancer des billets", "Fontaine", 0, 22)
	World.showChecks(0)
end

-- Lingots cachés : chaque client efface ceux qu'il a déjà trouvés
World.race = nil :: ProximityPrompt?
World.ingots = {} :: { Vector3 }
local function buildIngots(root: Instance)
	local folder = Instance.new("Folder")
	folder.Name = "Lingots"
	for i, p in ipairs(Config.Ingots) do
		local y = math.max(Relief.height(p[1], p[2]), 0) + 1.6
		local bar = part(folder, Vector3.new(2.4, 0.8, 1.1), CFrame.new(p[1], y, p[2]) * CFrame.Angles(0, i, 0.25), rgb(255, 200, 50), M.Metal, { Name = "Lingot" .. i, CanCollide = false, Reflectance = 0.3 })
		local spark = Instance.new("ParticleEmitter")
		spark.Texture = "rbxasset://textures/particles/sparkles_main.dds"
		spark.Color = ColorSequence.new(rgb(255, 226, 120))
		spark.Size = NumberSequence.new(0.5, 0)
		spark.Rate = 6
		spark.Lifetime = NumberRange.new(1, 1.6)
		spark.Speed = NumberRange.new(1.5, 3)
		spark.SpreadAngle = Vector2.new(180, 180)
		spark.Parent = bar
		World.ingots[i] = Vector3.new(p[1], y, p[2])
	end
	folder.Parent = root
end

-- Course : arche de départ et étapes (invisibles, chaque client affiche la sienne)
local function buildRace(root: Instance): ProximityPrompt
	local folder = Instance.new("Folder")
	folder.Name = "Course"
	local gates = Config.raceGates()
	for i, g in ipairs(gates) do
		local n = gates[i % #gates + 1]
		local y = math.max(Relief.height(g.X, g.Z), 0)
		part(folder, Vector3.new(1, 1, 1), CFrame.lookAt(Vector3.new(g.X, y, g.Z), Vector3.new(n.X, y, n.Z)), rgb(255, 255, 255), nil, { Name = "Etape" .. i, Transparency = 1, CanCollide = false, CanQuery = false })
	end
	local cf = (folder:FindFirstChild("Etape1") :: Part).CFrame
	for _, x in ipairs({ -15, 15 }) do
		part(folder, Vector3.new(1.6, 17, 1.6), cf * CFrame.new(x, 7.5, 0), rgb(232, 60, 60), M.Metal)
	end
	sign(part(folder, Vector3.new(31.6, 4, 1), cf * CFrame.new(0, 16, 0), rgb(24, 26, 34)), "🏁 GRAND TOUR DE LA VALLÉE", rgb(255, 255, 255), Enum.NormalId.Back)
	for i = 0, 15 do
		part(folder, Vector3.new(1.9, 1, 1.1), cf * CFrame.new(-14.25 + i * 1.9, 13.5, 0), if i % 2 == 0 then rgb(245, 245, 245) else rgb(30, 30, 34))
	end
	local panel = part(folder, Vector3.new(5, 4, 0.6), cf * CFrame.new(-20, 4, 0), rgb(255, 206, 70), M.Metal)
	part(folder, Vector3.new(0.6, 3, 0.6), cf * CFrame.new(-20, 1, 0), rgb(60, 64, 76), M.Metal)
	sign(panel, "🏁\nDÉPART", rgb(30, 30, 40), Enum.NormalId.Back)
	folder.Parent = root
	return prompt(panel, "Démarrer la course", "Grand tour", 0, 26)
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

-- Véhicule fixé sous le joueur : trottinette, moto ou voiture de sport
function World.ride(root: BasePart, level: number): Model
	local m = Instance.new("Model")
	m.Name = "Vehicule"
	local cf = root.CFrame * CFrame.new(0, -3, 0) -- au niveau du sol
	local dark, red, back = rgb(34, 36, 44), rgb(214, 40, 48), CFrame.Angles(0, math.pi, 0)
	local shiny = { Reflectance = 0.15 }
	if level == 1 then
		part(m, Vector3.new(1.1, 0.25, 4.4), cf * CFrame.new(0, 0.25, -0.4), rgb(255, 206, 70), M.Metal)
		part(m, Vector3.new(0.25, 3.8, 0.25), cf * CFrame.new(0, 2, -2.6), dark, M.Metal)
		part(m, Vector3.new(2.2, 0.25, 0.25), cf * CFrame.new(0, 3.9, -2.6), dark, M.Rubber)
		part(m, Vector3.new(0.4, 0.4, 0.2), cf * CFrame.new(0, 3.5, -2.8), rgb(255, 250, 210), M.Neon)
		for _, z in ipairs({ -2.6, 1.6 }) do
			cylinder(m, 0.45, 0.3, cf * CFrame.new(0, 0.45, z), rgb(28, 28, 32), M.Rubber, true)
		end
	elseif level == 2 then
		for _, z in ipairs({ -2.9, 2.6 }) do
			cylinder(m, 1.15, 0.7, cf * CFrame.new(0, 1.15, z), rgb(26, 26, 30), M.Rubber, true)
			cylinder(m, 0.6, 0.76, cf * CFrame.new(0, 1.15, z), rgb(190, 194, 204), M.Metal, true)
		end
		part(m, Vector3.new(0.9, 1.1, 2.6), cf * CFrame.new(0, 1.3, -0.1), rgb(120, 124, 134), M.Metal)
		part(m, Vector3.new(1.1, 0.8, 1.8), cf * CFrame.new(0, 2.2, -1.2), red, nil, shiny)
		part(m, Vector3.new(1, 0.4, 2.4), cf * CFrame.new(0, 2, 0.9), dark, M.Leather)
		wedge(m, Vector3.new(0.9, 0.6, 1.3), cf * CFrame.new(0, 2.1, 2.6) * back, red, nil, shiny)
		part(m, Vector3.new(0.3, 2.6, 0.3), cf * CFrame.new(0, 2.2, -2.5) * CFrame.Angles(math.rad(22), 0, 0), rgb(190, 194, 204), M.Metal)
		part(m, Vector3.new(2.6, 0.25, 0.25), cf * CFrame.new(0, 3.3, -2), dark, M.Rubber)
		part(m, Vector3.new(0.8, 0.6, 0.3), cf * CFrame.new(0, 2.8, -2.8), rgb(255, 250, 215), M.Neon)
		part(m, Vector3.new(0.7, 0.25, 0.2), cf * CFrame.new(0, 2.1, 3.25), rgb(255, 50, 50), M.Neon)
		for _, x in ipairs({ -0.65, 0.65 }) do
			cylinder(m, 0.22, 2.6, cf * CFrame.new(x, 0.8, 1.6) * CFrame.Angles(0, math.rad(90), 0), rgb(200, 204, 212), M.Metal, true)
		end
	else
		part(m, Vector3.new(6, 1, 11.4), cf * CFrame.new(0, 1.2, 0), red, nil, shiny)
		wedge(m, Vector3.new(5.8, 0.8, 4), cf * CFrame.new(0, 2.1, -3.6), red, nil, shiny) -- capot
		part(m, Vector3.new(5.8, 0.9, 2.4), cf * CFrame.new(0, 2.1, 4.2), red, nil, shiny)
		for _, x in ipairs({ -2.6, 2.6 }) do
			part(m, Vector3.new(0.5, 0.9, 5), cf * CFrame.new(x, 2.1, 0.6), red, nil, shiny) -- portières
			part(m, Vector3.new(1.3, 0.3, 0.2), cf * CFrame.new(x * 0.8, 1.6, -5.72), rgb(255, 250, 220), M.Neon)
			part(m, Vector3.new(1.5, 0.3, 0.2), cf * CFrame.new(x * 0.8, 1.9, 5.72), rgb(255, 40, 40), M.Neon)
			part(m, Vector3.new(0.4, 0.9, 0.4), cf * CFrame.new(x * 0.8, 2.9, 5), dark, M.Metal)
			for _, z in ipairs({ -3.6, 3.6 }) do
				cylinder(m, 1.1, 0.9, cf * CFrame.new(x * 1.06, 1.1, z), rgb(24, 24, 28), M.Rubber, true)
				cylinder(m, 0.65, 1, cf * CFrame.new(x * 1.06, 1.1, z), rgb(255, 206, 90), M.Metal, true)
			end
		end
		part(m, Vector3.new(0.7, 0.05, 11.45), cf * CFrame.new(0, 1.74, 0), rgb(250, 250, 250))
		part(m, Vector3.new(5.2, 1.2, 0.15), cf * CFrame.new(0, 3, -1.9) * CFrame.Angles(math.rad(-28), 0, 0), rgb(150, 200, 225), M.Glass, { Transparency = 0.5 })
		part(m, Vector3.new(4.6, 0.5, 2), cf * CFrame.new(0, 1.9, 0.6), dark, M.Leather) -- banquette
		part(m, Vector3.new(4.6, 1.8, 0.5), cf * CFrame.new(0, 2.9, 1.9) * CFrame.Angles(math.rad(-8), 0, 0), dark, M.Leather)
		part(m, Vector3.new(6, 0.25, 1.4), cf * CFrame.new(0, 3.4, 5.1), dark, M.Metal) -- aileron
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
	Lighting.GlobalShadows = true
	Lighting.ShadowSoftness = 0.25
	Lighting.EnvironmentDiffuseScale = 0.6
	Lighting.EnvironmentSpecularScale = 1
	Lighting.GeographicLatitude = 32 -- soleil de biais : de longues ombres dans les rues
	World.setTime(0)
	effect("Atmosphere", { Density = 0.24, Offset = 0.1, Color = rgb(204, 214, 232), Decay = rgb(255, 196, 140), Glare = 0.25, Haze = 1 })
	effect("BloomEffect", { Intensity = 0.45, Size = 24, Threshold = 1.3 })
	effect("SunRaysEffect", { Intensity = 0.07, Spread = 0.8 })
	grade.Contrast = 0.08
	grade.Saturation = 0.12
	grade.Parent = Lighting
	local terrain = workspace:FindFirstChildOfClass("Terrain")
	if terrain then
		local clouds = Instance.new("Clouds")
		clouds.Cover = 0.55
		clouds.Density = 0.55
		clouds.Color = rgb(255, 250, 244)
		clouds.Parent = terrain
		task.spawn(Relief.build, terrain) -- par morceaux, pendant que les joueurs arrivent
	end

	local root = Instance.new("Folder")
	root.Name = "Carte"
	buildCity(root)
	buildValley(root)
	buildFronts(root)
	buildShops(root)
	buildIngots(root)
	World.race = buildRace(root)

	-- fontaine et pièce géante au centre
	cylinder(root, 12, 1.6, CFrame.new(0, 0.8, 0), rgb(214, 210, 204), M.Marble)
	cylinder(root, 10.8, 0.3, CFrame.new(0, 1.6, 0), rgb(96, 180, 230), M.Glass)
	cylinder(root, 2.4, 6, CFrame.new(0, 3, 0), rgb(214, 210, 204), M.Marble)
	cylinder(root, 5, 0.6, CFrame.new(0, 4.2, 0), rgb(214, 210, 204), M.Marble)
	local jet = part(root, Vector3.new(8, 0.2, 8), CFrame.new(0, 4.6, 0), rgb(96, 180, 230), M.Glass, { CanCollide = false, Transparency = 0.4 })
	local water = Instance.new("ParticleEmitter")
	water.Texture = "rbxasset://textures/particles/smoke_main.dds"
	water.Color = ColorSequence.new(rgb(200, 232, 255))
	water.Transparency = NumberSequence.new(0.55, 1)
	water.Size = NumberSequence.new(0.7, 1.6)
	water.Rate = 24
	water.Lifetime = NumberRange.new(0.9, 1.2)
	water.Speed = NumberRange.new(9, 12)
	water.SpreadAngle = Vector2.new(50, 50)
	water.Acceleration = Vector3.new(0, -26, 0)
	water.Parent = jet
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
		allPlots[i] = plots[i]
	end
	plotFolder.Parent = workspace
	root.Parent = workspace
	return plots, buyers, { prompt = rebirthPrompt, position = kiosk.CFrame.Position }, dealers
end

function World.policeCar(): Model
	local model = Instance.new("Model")
	model.Name = "Police"
	local free = { CanCollide = false, CanQuery = false, CanTouch = false }
	local shiny = { CanCollide = false, CanQuery = false, Reflectance = 0.12 }
	local white, glass = rgb(245, 246, 250), rgb(40, 56, 74)
	local body = part(model, Vector3.new(6, 1.7, 12), CFrame.new(0, 2, 0), white, nil, shiny)
	part(model, Vector3.new(6.1, 0.7, 12.1), CFrame.new(0, 1.8, 0), rgb(36, 74, 170), nil, free)
	part(model, Vector3.new(5.2, 1.8, 3.4), CFrame.new(0, 3.75, 0.9), glass, M.Glass, free)
	wedge(model, Vector3.new(5.2, 1.8, 2.2), CFrame.new(0, 3.75, -1.9), glass, M.Glass, free)
	wedge(model, Vector3.new(5.2, 1.8, 1.8), CFrame.new(0, 3.75, 3.5) * CFrame.Angles(0, math.pi, 0), glass, M.Glass, free)
	part(model, Vector3.new(5, 0.3, 3.7), CFrame.new(0, 4.75, 0.9), white, nil, shiny)
	for _, z in ipairs({ -1, 1 }) do
		part(model, Vector3.new(6.2, 0.6, 0.6), CFrame.new(0, 1.3, z * 6), DARK, nil, free)
		for _, x in ipairs({ -2.2, 2.2 }) do
			part(model, Vector3.new(1.3, 0.5, 0.2), CFrame.new(x, 2.4, z * 6.02), if z < 0 then rgb(255, 250, 225) else rgb(230, 50, 50), M.Neon, free)
		end
	end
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
			cylinder(model, 1.1, 0.8, CFrame.new(x, 1.1, z), rgb(24, 24, 28), M.Rubber, true)
			cylinder(model, 0.6, 0.9, CFrame.new(x, 1.1, z), rgb(196, 200, 210), M.Metal, true)
		end
	end
	return rig(model, body)
end

return World
