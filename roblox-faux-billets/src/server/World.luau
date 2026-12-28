--!strict
-- Construit toute la carte par code : place centrale, clients, entrepôts et machines.
local ReplicatedStorage = game:GetService("ReplicatedStorage")
local Lighting = game:GetService("Lighting")
local Config = require(ReplicatedStorage.Shared.Config)

local World = {}

World.PLOTS = 6
World.PLOT_RADIUS = 150
World.BUYER_RADIUS = 66
World.HALF_X = 28
World.HALF_Z = 24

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
		part(m, Vector3.new(9, 0.6, 5), cf * CFrame.new(0, 2.8, 0), WOOD, M.WoodPlanks)
		for _, x in ipairs({ -4, 4 }) do
			part(m, Vector3.new(0.6, 2.5, 4.4), cf * CFrame.new(x, 1.25, 0), WOOD, M.Wood)
		end
		for i, c in ipairs({ rgb(225, 60, 55), rgb(55, 100, 220), rgb(60, 165, 80), rgb(255, 200, 40) }) do
			cylinder(m, 0.22, 2, cf * CFrame.new(-3 + i * 1.2, 3.3, -0.6 + i * 0.3) * CFrame.Angles(0, i, 0), c, nil, true)
		end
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

-- Emplacement de chaque machine dans l'entrepôt (local : -Z = entrée, +Z = fond)
local STATIONS: { [string]: { any } } = {
	presse = { 0, 14, 0 },
	papier = { -22, 8, -90 },
	encre = { -22, -3, -90 },
	livreur = { -22, -15, -90 },
	gravure = { 22, 8, 90 },
	hologramme = { 22, -3, 90 },
	stockage = { 22, -15, 90 },
	avocat = { 15, 18, 0 },
}
World.CRATE = CFrame.new(0, 0, -11)

export type Plot = {
	index: number,
	model: Model,
	cf: CFrame,
	sign: TextLabel,
	info: TextLabel,
	stations: { [string]: { model: Model, gear: Model, cf: CFrame, prompt: ProximityPrompt, title: TextLabel, price: TextLabel } },
	handPrompt: ProximityPrompt,
	crateLabel: TextLabel,
	stack: Part,
}

function World.setGear(plot: Plot, id: string, level: number)
	local line = Config.LineById[id]
	local s = plot.stations[id]
	s.gear:ClearAllChildren()
	gear[id](s.gear, s.cf, level, line.color)
	local cost = Config.cost(id, level)
	s.title.Text = `{line.icon} {line.names[level + 1]}`
	s.price.Text = if cost then `Améliorer : {Config.money(cost)}` else "NIVEAU MAX"
	s.price.TextColor3 = if cost then rgb(130, 240, 140) else rgb(255, 210, 80)
	s.prompt.ObjectText = if cost then `{line.names[level + 2]} ({Config.money(cost)})` else line.title
	s.prompt.Enabled = cost ~= nil and plot.model:GetAttribute("Owner") ~= 0
end

function World.setStock(plot: Plot, stock: number, capacity: number)
	local fill = math.clamp(stock / capacity, 0, 1)
	local h = 0.1 + fill * 2.4
	plot.stack.Size = Vector3.new(4.4, h, 3.4)
	plot.stack.CFrame = plot.cf * World.CRATE * CFrame.new(0, 0.5 + h / 2, 0)
	plot.stack.Transparency = if stock > 0 then 0 else 1
	plot.crateLabel.Text = if stock >= capacity then `PLEIN ! {stock}/{capacity}` else `{stock}/{capacity} billets`
end

local function buildPlot(root: Instance, index: number): Plot
	local angle = (index - 1) * math.pi * 2 / World.PLOTS
	local pos = Vector3.new(math.sin(angle) * World.PLOT_RADIUS, 0, math.cos(angle) * World.PLOT_RADIUS)
	local cf = CFrame.lookAt(pos, Vector3.new())
	local model = Instance.new("Model")
	model.Name = "Entrepot" .. index
	model:SetAttribute("Owner", 0)
	model:SetAttribute("Interval", 1)
	model:SetAttribute("Tier", 1)
	model:SetAttribute("Running", false)
	model:SetAttribute("CF", cf)

	local brick, trim = rgb(146, 88, 74), rgb(64, 68, 82)
	part(model, Vector3.new(56, 1, 48), cf * CFrame.new(0, -0.4, 0), rgb(176, 178, 184), M.Concrete, { Name = "Floor" })
	part(model, Vector3.new(56, 16, 1), cf * CFrame.new(0, 8, 24), brick, M.Brick)
	part(model, Vector3.new(1, 16, 48), cf * CFrame.new(-28, 8, 0), brick, M.Brick)
	part(model, Vector3.new(1, 16, 48), cf * CFrame.new(28, 8, 0), brick, M.Brick)
	part(model, Vector3.new(17, 16, 1), cf * CFrame.new(-19.5, 8, -24), brick, M.Brick)
	part(model, Vector3.new(17, 16, 1), cf * CFrame.new(19.5, 8, -24), brick, M.Brick)
	part(model, Vector3.new(57.6, 1, 1.8), cf * CFrame.new(0, 16.4, 24), trim, M.Metal)
	part(model, Vector3.new(1.8, 1, 48), cf * CFrame.new(-28, 16.4, 0), trim, M.Metal)
	part(model, Vector3.new(1.8, 1, 48), cf * CFrame.new(28, 16.4, 0), trim, M.Metal)
	for _, z in ipairs({ -8, 8 }) do -- poutres (pas de toit : la caméra voit l'intérieur)
		part(model, Vector3.new(56, 0.8, 0.8), cf * CFrame.new(0, 16.2, z), trim, M.Metal)
		local lamp = part(model, Vector3.new(8, 0.3, 1), cf * CFrame.new(0, 15.6, z), rgb(255, 236, 190), M.Neon)
		local light = Instance.new("PointLight")
		light.Range = 34
		light.Brightness = 0.8
		light.Color = rgb(255, 226, 180)
		light.Parent = lamp
	end
	local front = part(model, Vector3.new(57.6, 7, 1.4), cf * CFrame.new(0, 14.4, -24.2), trim, M.Metal)
	local signLabel = sign(front, "ENTREPÔT LIBRE", rgb(255, 220, 110), Enum.NormalId.Front)
	-- marquage au sol
	for _, x in ipairs({ -8, 8 }) do
		part(model, Vector3.new(0.5, 0.05, 40), cf * CFrame.new(x, 0.12, -3), rgb(250, 205, 70), nil, { CanCollide = false })
	end
	part(model, Vector3.new(22, 0.06, 3), cf * CFrame.new(0, 0.13, -22), rgb(80, 210, 120), M.Neon, { CanCollide = false, Transparency = 0.35 })

	-- écran du fond avec le billet en cours
	local screen = part(model, Vector3.new(17.6, 8, 0.4), cf * CFrame.new(-13, 11, 23.2), rgb(24, 26, 34), nil, { Name = "Screen" })
	local screenGui = Instance.new("SurfaceGui")
	screenGui.Name = "BillGui"
	screenGui.Face = Enum.NormalId.Front
	screenGui.CanvasSize = Vector2.new(528, 240)
	screenGui.SizingMode = Enum.SurfaceGuiSizingMode.FixedSize
	screenGui.Parent = screen
	local infoPart = part(model, Vector3.new(25, 3, 0.4), cf * CFrame.new(12, 13.4, 23.2), rgb(24, 26, 34))
	local info = sign(infoPart, "", rgb(255, 255, 255), Enum.NormalId.Front)

	-- convoyeur
	part(model, Vector3.new(4.4, 0.4, 20), cf * CFrame.new(0, 2.6, 1.5), rgb(40, 42, 50), M.Rubber)
	for _, x in ipairs({ -2.4, 2.4 }) do
		part(model, Vector3.new(0.4, 0.8, 20), cf * CFrame.new(x, 2.7, 1.5), METAL, M.Metal)
		for _, z in ipairs({ -7, 1, 9 }) do
			part(model, Vector3.new(0.5, 2.4, 0.5), cf * CFrame.new(x, 1.2, z), METAL, M.Metal)
		end
	end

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

	-- table de dessin à la main
	local tableCf = cf * CFrame.new(-13, 0, 17)
	part(model, Vector3.new(6, 0.5, 3.6), tableCf * CFrame.new(0, 2.8, 0), WOOD, M.WoodPlanks)
	for _, x in ipairs({ -2.6, 2.6 }) do
		part(model, Vector3.new(0.5, 2.6, 3), tableCf * CFrame.new(x, 1.3, 0), WOOD, M.Wood)
	end
	local pad = part(model, Vector3.new(3, 0.1, 1.5), tableCf * CFrame.new(0, 3.1, 0) * CFrame.Angles(0, 0.15, 0), rgb(250, 246, 228), M.Fabric)
	cylinder(model, 0.12, 1.6, tableCf * CFrame.new(2, 3.2, 0) * CFrame.Angles(0, 0.7, 0), rgb(225, 60, 55), nil, true)
	billboardText(billboard(pad, 2.6, 8, 1.3, 60), "Title", 0, 1, "✏️ Dessine à la main", rgb(255, 255, 255))
	local handPrompt = prompt(pad, "Dessiner un billet", "Table de dessin", 0, 9)
	handPrompt.Enabled = false

	local plot: Plot = {
		index = index, model = model, cf = cf, sign = signLabel, info = info, stations = {},
		handPrompt = handPrompt, crateLabel = crateLabel, stack = stack,
	}
	for _, line in ipairs(Config.Lines) do
		local spot = STATIONS[line.id]
		local scf = cf * CFrame.new(spot[1], 0.1, spot[2]) * CFrame.Angles(0, math.rad(spot[3]), 0)
		local sm = Instance.new("Model")
		sm.Name = line.id
		local base = part(sm, Vector3.new(8, 0.2, 7), scf * CFrame.new(0, 0.02, 0), line.color, nil, { Name = "Base" })
		local gm = Instance.new("Model")
		gm.Name = "Gear"
		gm.Parent = sm
		local anchor = part(sm, Vector3.new(1, 1, 1), scf * CFrame.new(0, 3, -3.4), line.color, nil, { Name = "Anchor", Transparency = 1, CanCollide = false, CanQuery = false })
		local gui = billboard(base, if line.id == "presse" then 11 else 8.2, 10, 2.6, 60)
		sm.Parent = model
		plot.stations[line.id] = {
			model = sm, gear = gm, cf = scf,
			prompt = prompt(anchor, "Améliorer", line.title, 0.25, 9),
			title = billboardText(gui, "Title", 0, 0.52, line.title, rgb(255, 255, 255)),
			price = billboardText(gui, "Price", 0.52, 0.48, "", rgb(130, 240, 140)),
		}
	end
	model.Parent = root
	for _, line in ipairs(Config.Lines) do
		World.setGear(plot, line.id, 0)
	end
	return plot
end

local function buildBuyer(root: Instance, index: number, buyer): (ProximityPrompt, Vector3)
	local angle = (index - 0.5) * math.pi * 2 / World.PLOTS
	local pos = Vector3.new(math.sin(angle) * World.BUYER_RADIUS, 0, math.cos(angle) * World.BUYER_RADIUS)
	local cf = CFrame.lookAt(pos, Vector3.new())
	local model = Instance.new("Model")
	model.Name = "Client_" .. buyer.id
	local wall = buyer.color:Lerp(rgb(245, 240, 230), 0.55)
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
	billboardText(gui, "Mult", 0.4, 0.32, `paie x{buyer.mult}`, rgb(130, 240, 140))
	billboardText(gui, "Min", 0.72, 0.28, if buyer.min == 0 then "accepte tout" else `réalisme {buyer.min} % minimum`, rgb(255, 215, 120))
	local p = prompt(head, "Vendre le sac", buyer.name, 0.4, 11)
	model.Parent = root
	return p, (cf * CFrame.new(0, 0, -5)).Position
end

local function tree(root: Instance, x: number, z: number, s: number)
	cylinder(root, 0.8 * s, 7 * s, CFrame.new(x, 3.5 * s, z), rgb(110, 78, 54), M.Wood)
	part(root, Vector3.new(8, 7, 8) * s, CFrame.new(x, 9 * s, z), rgb(88, 158, 84), M.Grass, { Shape = Enum.PartType.Ball })
	part(root, Vector3.new(5.6, 5, 5.6) * s, CFrame.new(x + 1.4 * s, 12.4 * s, z), rgb(110, 180, 96), M.Grass, { Shape = Enum.PartType.Ball })
end

function World.build()
	Lighting.ClockTime = 16.2
	Lighting.Brightness = 2.4
	Lighting.Ambient = rgb(120, 118, 130)
	Lighting.OutdoorAmbient = rgb(140, 138, 150)
	local atmosphere = Instance.new("Atmosphere")
	atmosphere.Density = 0.28
	atmosphere.Color = rgb(255, 226, 196)
	atmosphere.Parent = Lighting

	local root = Instance.new("Folder")
	root.Name = "Carte"
	part(root, Vector3.new(640, 4, 640), CFrame.new(0, -2.1, 0), rgb(112, 168, 92), M.Grass, { Name = "Ground" })
	cylinder(root, 84, 0.6, CFrame.new(0, -0.3, 0), rgb(196, 188, 176), M.Cobblestone)
	cylinder(root, 60, 0.6, CFrame.new(0, -0.25, 0), rgb(222, 214, 200), M.Cobblestone)
	for i = 1, World.PLOTS do
		local a = (i - 1) * math.pi * 2 / World.PLOTS
		local dir = CFrame.Angles(0, a, 0)
		part(root, Vector3.new(18, 0.5, 48), dir * CFrame.new(0, -0.26, 104), rgb(74, 78, 88), M.Asphalt)
		for d = 0, 3 do
			part(root, Vector3.new(0.7, 0.1, 6), dir * CFrame.new(0, 0.02, 88 + d * 11), rgb(245, 240, 220), nil, { CanCollide = false })
		end
		for _, side in ipairs({ -13, 13 }) do
			local lampCf = dir * CFrame.new(side, 0, 104)
			cylinder(root, 0.35, 12, lampCf * CFrame.new(0, 6, 0), DARK, M.Metal)
			part(root, Vector3.new(1.8, 1.8, 1.8), lampCf * CFrame.new(0, 12.6, 0), rgb(255, 232, 170), M.Neon, { Shape = Enum.PartType.Ball })
		end
		local mid = a + math.pi / World.PLOTS
		for k, r in ipairs({ 118, 146, 176, 205 }) do
			local off = if k % 2 == 0 then 0.09 else -0.07
			tree(root, math.sin(mid + off) * r, math.cos(mid + off) * r, 0.9 + k * 0.12)
		end
	end

	-- fontaine et pièce géante au centre
	cylinder(root, 13, 1.6, CFrame.new(0, 0.8, 0), rgb(214, 210, 204), M.Marble)
	cylinder(root, 11.8, 0.3, CFrame.new(0, 1.6, 0), rgb(96, 180, 230), M.Glass)
	cylinder(root, 2.4, 6, CFrame.new(0, 3, 0), rgb(214, 210, 204), M.Marble)
	local coin = cylinder(root, 6, 1.4, CFrame.new(0, 12, 0), rgb(255, 200, 60), M.Metal, true)
	coin.Name = "Coin"
	sign(coin, "$", rgb(150, 96, 10), Enum.NormalId.Right)
	sign(coin, "$", rgb(150, 96, 10), Enum.NormalId.Left)

	local spawn = Instance.new("SpawnLocation")
	spawn.Anchored = true
	spawn.Size = Vector3.new(12, 0.6, 6)
	spawn.CFrame = CFrame.new(0, 0.2, 26) * CFrame.Angles(0, math.rad(180), 0)
	spawn.Color = rgb(90, 200, 130)
	spawn.Neutral = true
	spawn.Duration = 0
	spawn.Parent = root

	-- 6e bâtiment : changer d'identité (renaissance)
	local a = (World.PLOTS - 0.5) * math.pi * 2 / World.PLOTS
	local cf = CFrame.lookAt(Vector3.new(math.sin(a) * World.BUYER_RADIUS, 0, math.cos(a) * World.BUYER_RADIUS), Vector3.new())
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
	airport.Parent = root

	local buyers = {}
	for i, buyer in ipairs(Config.Buyers) do
		local p, pos = buildBuyer(root, i, buyer)
		buyers[i] = { prompt = p, position = pos }
	end
	local plotFolder = Instance.new("Folder")
	plotFolder.Name = "Entrepots"
	local plots: { Plot } = {}
	for i = 1, World.PLOTS do
		plots[i] = buildPlot(plotFolder, i)
	end
	plotFolder.Parent = workspace
	root.Parent = workspace
	return plots, buyers, { prompt = rebirthPrompt, position = kiosk.CFrame.Position }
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
