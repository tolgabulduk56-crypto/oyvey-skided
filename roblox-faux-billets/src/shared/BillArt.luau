--!strict
-- Dessine le billet du jeu (monnaie imaginaire, le "Blox") pour chaque palier de réalisme.
-- Toile fixe de 440 x 200 pixels, agrandie avec un UIScale.
local BillArt = {}

BillArt.WIDTH = 440
BillArt.HEIGHT = 200

local INK = Color3.fromRGB(40, 40, 48)

local function rgb(r: number, g: number, b: number)
	return Color3.fromRGB(r, g, b)
end

local function box(parent: Instance, x: number, y: number, w: number, h: number, color: Color3, z: number?): Frame
	local f = Instance.new("Frame")
	f.AnchorPoint = Vector2.new(0.5, 0.5)
	f.Position = UDim2.fromOffset(x, y)
	f.Size = UDim2.fromOffset(w, h)
	f.BackgroundColor3 = color
	f.BorderSizePixel = 0
	f.ZIndex = z or 2
	f.Parent = parent
	return f
end

local function round(f: GuiObject, radius: number)
	local c = Instance.new("UICorner")
	c.CornerRadius = if radius < 0 then UDim.new(1, 0) else UDim.new(0, radius)
	c.Parent = f
end

local function stroke(f: GuiObject, color: Color3, thickness: number, transparency: number?)
	local s = Instance.new("UIStroke")
	s.Color = color
	s.Thickness = thickness
	s.Transparency = transparency or 0
	s.ApplyStrokeMode = Enum.ApplyStrokeMode.Border
	s.Parent = f
end

local function ring(parent: Instance, x: number, y: number, w: number, h: number, color: Color3, thickness: number, transparency: number?, z: number?)
	local f = box(parent, x, y, w, h, color, z)
	f.BackgroundTransparency = 1
	round(f, -1)
	stroke(f, color, thickness, transparency)
	return f
end

local function text(parent: Instance, str: string, x: number, y: number, w: number, h: number, size: number, color: Color3, font: Enum.Font, rot: number?, z: number?): TextLabel
	local t = Instance.new("TextLabel")
	t.AnchorPoint = Vector2.new(0.5, 0.5)
	t.Position = UDim2.fromOffset(x, y)
	t.Size = UDim2.fromOffset(w, h)
	t.BackgroundTransparency = 1
	t.Text = str
	t.TextSize = size
	t.TextColor3 = color
	t.Font = font
	t.Rotation = rot or 0
	t.ZIndex = z or 4
	t.Parent = parent
	return t
end

local function gradient(f: Instance, colors: { Color3 }, rot: number)
	local keys = {}
	for i, c in ipairs(colors) do
		table.insert(keys, ColorSequenceKeypoint.new((i - 1) / (#colors - 1), c))
	end
	local g = Instance.new("UIGradient")
	g.Color = ColorSequence.new(keys)
	g.Rotation = rot
	g.Parent = f
end

-- Bonhomme bâton maladroit (paliers 1 et 2)
local function doodle(parent: Instance, x: number, y: number, color: Color3, thick: number)
	ring(parent, x, y - 22, 52, 48, color, thick, 0, 3)
	box(parent, x - 10, y - 28, 6, 8, color, 3)
	box(parent, x + 9, y - 30, 7, 6, color, 3)
	box(parent, x, y - 12, 22, thick, color, 3).Rotation = -8
	box(parent, x, y + 24, thick, 44, color, 3).Rotation = 3
	box(parent, x, y + 16, 50, thick, color, 3).Rotation = -12
	box(parent, x - 9, y + 54, thick, 28, color, 3).Rotation = 32
	box(parent, x + 9, y + 54, thick, 28, color, 3).Rotation = -30
end

-- Portrait officiel : un personnage carré couronné, de plus en plus détaillé
local function portrait(parent: Instance, x: number, y: number, main: Color3, light: Color3, detail: number)
	local back = box(parent, x, y, 104, 136, light, 3)
	round(back, -1)
	stroke(back, main, 3)
	if detail >= 2 then
		ring(parent, x, y, 114, 146, main, 1, 0.3, 3)
		for i = 1, 5 do
			ring(parent, x, y, 104 - i * 16, 136 - i * 18, main, 1, 0.75, 3)
		end
	end
	local body = box(parent, x, y + 40, 62, 30, main, 4)
	round(body, 8)
	local head = box(parent, x, y + 2, 44, 44, light, 5)
	round(head, 10)
	stroke(head, main, 3)
	box(parent, x - 9, y - 2, 5, 9, main, 6)
	box(parent, x + 9, y - 2, 5, 9, main, 6)
	round(box(parent, x, y + 12, 20, 4, main, 6), -1)
	for i = -1, 1 do
		local spike = box(parent, x + i * 14, y - 26, 12, 12, main, 4)
		spike.Rotation = 45
	end
	box(parent, x, y - 22, 44, 9, main, 5)
	if detail >= 2 then
		box(parent, x, y + 40, 8, 26, light, 5)
		for i = -1, 1 do
			round(box(parent, x + i * 14, y - 22, 4, 4, light, 6), -1)
		end
	end
	if detail >= 3 then
		for i = 0, 6 do
			local hatch = box(parent, x + 17, y - 12 + i * 5, 9, 1, main, 6)
			hatch.Rotation = -35
			hatch.BackgroundTransparency = 0.3
		end
	end
end

local function rosette(parent: Instance, x: number, y: number, size: number, color: Color3, petals: number)
	for i = 0, petals - 1 do
		local e = ring(parent, x, y, size, size * 0.42, color, 1, 0.45, 2)
		e.Rotation = i * 180 / petals
	end
end

local function waves(parent: Instance, color: Color3, count: number)
	for i = 1, count do
		-- reste dans la toile : Roblox ne découpe pas les éléments tournés
		local l = box(parent, 220, 30 + 140 * (i - 1) / (count - 1), 428, 1, color, 1)
		l.Rotation = if i % 2 == 0 then 7 else -7
		l.BackgroundTransparency = 0.6
	end
end

local function corners(parent: Instance, color: Color3, size: number, font: Enum.Font)
	text(parent, "100", 48, 32, 80, 34, size, color, font)
	text(parent, "100", 392, 168, 80, 34, size, color, font)
end

local draw: { (Frame) -> () } = {}

draw[1] = function(c)
	c.BackgroundColor3 = rgb(250, 246, 228)
	local red, blue, green = rgb(225, 60, 55), rgb(55, 100, 220), rgb(60, 165, 80)
	for i = 1, 7 do -- lignes de cahier
		box(c, 220, i * 26, 440, 1, rgb(170, 200, 235), 1)
	end
	box(c, 52, 100, 2, 200, rgb(240, 150, 150), 1)
	box(c, 216, 16, 390, 5, green).Rotation = 1.5
	box(c, 224, 184, 380, 5, green).Rotation = -2
	box(c, 18, 98, 5, 160, green).Rotation = -3
	box(c, 422, 104, 5, 156, green).Rotation = 2
	doodle(c, 112, 92, blue, 5)
	text(c, "1OO", 285, 78, 220, 90, 84, red, Enum.Font.IndieFlower, -6)
	text(c, "bloks (vrai)", 290, 146, 220, 40, 34, blue, Enum.Font.IndieFlower, 4)
	for i = 0, 4 do -- gros coup de feutre
		box(c, 384, 34 + i * 6, 46 - i * 4, 4, rgb(255, 200, 40), 3).Rotation = -14 + i * 3
	end
end

draw[2] = function(c)
	c.BackgroundColor3 = rgb(246, 246, 240)
	local green, dark = rgb(90, 170, 95), rgb(50, 110, 60)
	local b = box(c, 220, 100, 410, 172, green, 1)
	b.BackgroundTransparency = 0.85
	stroke(b, green, 5)
	for i = 0, 11 do -- coloriage au crayon
		local l = box(c, 60 + i * 30, 100, 3, 160, green, 1)
		l.Rotation = 14
		l.BackgroundTransparency = 0.6
	end
	local moon = ring(c, 112, 100, 120, 140, dark, 4, 0, 3)
	moon.BackgroundTransparency = 0
	moon.BackgroundColor3 = rgb(246, 246, 240)
	doodle(c, 112, 88, dark, 4)
	text(c, "100", 290, 82, 220, 90, 86, dark, Enum.Font.PatrickHand, -2)
	text(c, "BLOX", 290, 144, 220, 44, 42, green, Enum.Font.PatrickHand)
end

draw[3] = function(c)
	c.BackgroundColor3 = rgb(222, 222, 220)
	local g1, g2 = rgb(90, 90, 92), rgb(150, 150, 152)
	stroke(box(c, 226, 104, 400, 168, rgb(210, 210, 208), 1), g1, 4)
	portrait(c, 114, 104, g1, rgb(205, 205, 205), 1)
	text(c, "100", 294, 88, 220, 90, 82, g2, Enum.Font.GothamBold) -- impression en double
	text(c, "100", 286, 84, 220, 90, 82, g1, Enum.Font.GothamBold)
	text(c, "BLOX", 288, 144, 200, 40, 32, g1, Enum.Font.GothamBold)
	for i, x in ipairs({ 58, 196, 340, 402 }) do -- traces de toner
		local l = box(c, x, 100, 2 + i * 2, 200, rgb(60, 60, 60), 7)
		l.BackgroundTransparency = 0.72
	end
	local smear = box(c, 330, 26, 190, 26, rgb(245, 245, 245), 7)
	smear.Rotation = -3
	smear.BackgroundTransparency = 0.2
end

draw[4] = function(c)
	local pink, dark, pale = rgb(255, 176, 208), rgb(196, 60, 120), rgb(255, 226, 238)
	c.BackgroundColor3 = pink
	local inner = box(c, 220, 100, 408, 168, pale, 1)
	round(inner, 16)
	stroke(inner, dark, 5)
	portrait(c, 112, 100, dark, pink, 1)
	text(c, "100", 290, 80, 220, 90, 88, dark, Enum.Font.FredokaOne)
	text(c, "BLOX POUR JOUER", 290, 140, 230, 30, 22, dark, Enum.Font.FredokaOne)
	for _, p in ipairs({ { 38, 36 }, { 402, 36 }, { 38, 164 }, { 402, 164 } }) do
		round(box(c, p[1], p[2], 18, 18, dark, 3), -1)
	end
end

draw[5] = function(c)
	local main, pale = rgb(62, 122, 74), rgb(206, 226, 200)
	c.BackgroundColor3 = pale
	waves(c, main, 5)
	stroke(box(c, 220, 100, 414, 174, pale, 0), main, 6)
	portrait(c, 220, 100, main, rgb(226, 240, 220), 1)
	corners(c, main, 34, Enum.Font.Garamond)
	text(c, "BANQUE DE BLOXIE", 220, 22, 260, 16, 15, main, Enum.Font.Garamond)
	text(c, "100", 92, 108, 130, 70, 58, main, Enum.Font.Garamond)
	text(c, "BLOX", 350, 100, 130, 44, 38, main, Enum.Font.Garamond)
	text(c, "N° 000001", 92, 168, 130, 18, 15, INK, Enum.Font.Code)
end

draw[6] = function(c)
	local main, pale = rgb(30, 104, 96), rgb(200, 226, 218)
	c.BackgroundColor3 = pale
	gradient(c, { rgb(255, 255, 255), rgb(225, 240, 220), rgb(255, 255, 255) }, 20)
	waves(c, main, 11)
	rosette(c, 92, 104, 118, main, 8)
	rosette(c, 350, 104, 118, main, 8)
	stroke(box(c, 220, 100, 418, 178, pale, 0), main, 5)
	portrait(c, 220, 100, main, rgb(224, 240, 234), 2)
	corners(c, main, 34, Enum.Font.Garamond)
	text(c, "BANQUE ROYALE DE BLOXIE", 220, 17, 280, 16, 14, main, Enum.Font.Garamond)
	text(c, "100", 92, 104, 130, 70, 56, main, Enum.Font.Garamond)
	text(c, "CENT BLOX", 350, 104, 130, 30, 24, main, Enum.Font.Garamond)
	text(c, "BX 4815162", 84, 170, 130, 18, 14, rgb(160, 40, 40), Enum.Font.Code)
	text(c, "Le Trésorier", 352, 142, 120, 22, 18, INK, Enum.Font.IndieFlower, -4)
end

draw[7] = function(c)
	local main, pale = rgb(36, 70, 140), rgb(206, 218, 242)
	c.BackgroundColor3 = pale
	gradient(c, { rgb(255, 255, 255), rgb(255, 232, 214), rgb(226, 240, 255) }, 15)
	waves(c, main, 17)
	rosette(c, 92, 104, 128, main, 12)
	rosette(c, 344, 104, 128, main, 12)
	stroke(box(c, 220, 100, 420, 180, pale, 0), main, 4)
	stroke(box(c, 220, 100, 408, 168, pale, 0), main, 1)
	portrait(c, 220, 100, main, rgb(228, 236, 250), 3)
	local thread = box(c, 292, 100, 7, 200, rgb(150, 160, 180), 7)
	gradient(thread, { rgb(255, 255, 255), rgb(110, 120, 150), rgb(255, 255, 255), rgb(110, 120, 150) }, 90)
	corners(c, main, 34, Enum.Font.Garamond)
	text(c, "BANQUE ROYALE DE BLOXIE", 220, 20, 280, 16, 14, main, Enum.Font.Garamond)
	text(c, "100", 92, 104, 130, 70, 58, main, Enum.Font.Garamond)
	text(c, "CENT BLOX", 358, 104, 120, 30, 22, main, Enum.Font.Garamond)
	text(c, "BX 48151623 K", 90, 170, 130, 18, 14, rgb(160, 40, 40), Enum.Font.Code)
	text(c, "Le Trésorier", 358, 142, 110, 22, 18, INK, Enum.Font.IndieFlower, -4)
end

draw[8] = function(c)
	local main, pale, gold = rgb(92, 58, 20), rgb(250, 232, 190), rgb(214, 160, 40)
	c.BackgroundColor3 = pale
	gradient(c, { rgb(255, 255, 255), rgb(255, 226, 190), rgb(214, 240, 226), rgb(255, 255, 255) }, 15)
	waves(c, main, 21)
	rosette(c, 88, 104, 136, gold, 16)
	rosette(c, 88, 104, 90, main, 10)
	stroke(box(c, 220, 100, 422, 182, pale, 0), gold, 5)
	stroke(box(c, 220, 100, 410, 170, pale, 0), main, 1)
	portrait(c, 208, 100, main, rgb(255, 244, 218), 3)
	local holo = box(c, 306, 100, 42, 200, rgb(255, 255, 255), 5)
	gradient(holo, { rgb(255, 150, 190), rgb(255, 236, 140), rgb(140, 245, 200), rgb(130, 190, 255), rgb(220, 150, 255) }, 70)
	for i = 0, 4 do
		local d = box(c, 306, 20 + i * 40, 20, 20, rgb(255, 255, 255), 6)
		d.Rotation = 45
		d.BackgroundTransparency = 0.45
	end
	corners(c, main, 34, Enum.Font.Garamond)
	text(c, "BANQUE ROYALE DE BLOXIE", 186, 20, 200, 16, 13, main, Enum.Font.Garamond)
	text(c, "100", 88, 104, 130, 70, 60, main, Enum.Font.Garamond)
	text(c, "CENT", 380, 84, 100, 28, 24, main, Enum.Font.Garamond)
	text(c, "BLOX", 380, 110, 100, 28, 24, main, Enum.Font.Garamond)
	text(c, "BX 4815162342", 92, 172, 130, 16, 13, rgb(160, 40, 40), Enum.Font.Code)
	text(c, "Le Trésorier", 380, 138, 96, 20, 16, INK, Enum.Font.IndieFlower, -4)
end

-- Remplace le contenu de parent par le billet du palier donné, à la hauteur voulue en pixels.
function BillArt.draw(parent: Instance, tier: number, height: number): Frame
	local old = parent:FindFirstChild("Bill")
	if old then
		old:Destroy()
	end
	local holder = Instance.new("Frame")
	holder.Name = "Bill"
	holder.AnchorPoint = Vector2.new(0.5, 0.5)
	holder.Position = UDim2.fromScale(0.5, 0.5)
	holder.Size = UDim2.fromOffset(BillArt.WIDTH, BillArt.HEIGHT)
	holder.BorderSizePixel = 0
	holder.ClipsDescendants = true
	local scale = Instance.new("UIScale")
	scale.Scale = height / BillArt.HEIGHT
	scale.Parent = holder
	draw[tier](holder)
	holder.Parent = parent
	return holder
end

return BillArt
