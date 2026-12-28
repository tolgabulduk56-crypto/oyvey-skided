--!strict
-- Interface, effets et billets animés. N'envoie que des demandes : le serveur décide.
local Players = game:GetService("Players")
local ReplicatedStorage = game:GetService("ReplicatedStorage")
local RunService = game:GetService("RunService")
local TweenService = game:GetService("TweenService")
local UserInputService = game:GetService("UserInputService")
local MarketplaceService = game:GetService("MarketplaceService")
local ProximityPromptService = game:GetService("ProximityPromptService")
local SoundService = game:GetService("SoundService")

local Shared = ReplicatedStorage:WaitForChild("Shared")
local Config = require(Shared:WaitForChild("Config")) :: any
local BillArt = require(Shared:WaitForChild("BillArt")) :: any
local remotes = ReplicatedStorage:WaitForChild("Remotes")
local player = Players.LocalPlayer
local plotsFolder = workspace:WaitForChild("Entrepots")
local camera = workspace.CurrentCamera

local function rgb(r: number, g: number, b: number)
	return Color3.fromRGB(r, g, b)
end
-- vert coffre-fort, crème papier, or
local INK, PANEL, SOFT = rgb(8, 34, 32), rgb(18, 72, 62), rgb(38, 104, 88)
local WHITE, MUTED = rgb(255, 249, 230), rgb(176, 212, 194)
local GOLD, GREEN, RED = rgb(255, 206, 70), rgb(140, 226, 96), rgb(244, 88, 78)
local TITLE, BODY = Enum.Font.FredokaOne, Enum.Font.GothamBold

-- Petits outils d'interface ------------------------------------------------
local function make(class: string, parent: Instance?, props: { [string]: any }): any
	local o = Instance.new(class)
	for k, v in pairs(props) do
		(o :: any)[k] = v
	end
	o.Parent = parent
	return o
end

local function corner(parent: Instance, radius: number)
	make("UICorner", parent, { CornerRadius = UDim.new(0, radius) })
end

local function outline(parent: Instance, color: Color3, thickness: number): UIStroke
	return make("UIStroke", parent, { Color = color, Thickness = thickness, ApplyStrokeMode = Enum.ApplyStrokeMode.Border })
end

local function frame(parent: Instance, x: UDim2, size: UDim2, anchor: Vector2, color: Color3, radius: number): Frame
	local f = make("Frame", parent, { Position = x, Size = size, AnchorPoint = anchor, BackgroundColor3 = color, BorderSizePixel = 0 })
	corner(f, radius)
	return f
end

-- Bouton en relief : contour sombre et bord inférieur plus foncé
local function chunky(b: GuiObject)
	outline(b, INK, 3)
	make("UIGradient", b, { Rotation = 90, Color = ColorSequence.new({
		ColorSequenceKeypoint.new(0, Color3.new(1, 1, 1)), ColorSequenceKeypoint.new(0.86, Color3.new(1, 1, 1)),
		ColorSequenceKeypoint.new(0.87, rgb(176, 176, 176)), ColorSequenceKeypoint.new(1, rgb(176, 176, 176)),
	}) })
end

local function label(parent: Instance, x: number, y: number, w: number, h: number, str: string, size: number, color: Color3, font: Enum.Font, align: Enum.TextXAlignment?): TextLabel
	return make("TextLabel", parent, {
		Position = UDim2.fromOffset(x, y), Size = UDim2.fromOffset(w, h), BackgroundTransparency = 1,
		Text = str, TextSize = size, TextColor3 = color, Font = font,
		TextXAlignment = align or Enum.TextXAlignment.Left, TextTruncate = Enum.TextTruncate.AtEnd,
	})
end

local function bar(parent: Instance, x: number, y: number, w: number, h: number, color: Color3): (Frame, Frame)
	local back = frame(parent, UDim2.fromOffset(x, y), UDim2.fromOffset(w, h), Vector2.zero, INK, h // 2)
	local fill = frame(back, UDim2.fromOffset(0, 0), UDim2.fromScale(0, 1), Vector2.zero, color, h // 2)
	return back, fill
end

local function tween(o: Instance, time: number, goal: { [string]: any }, style: Enum.EasingStyle?)
	local t = TweenService:Create(o, TweenInfo.new(time, style or Enum.EasingStyle.Quad, Enum.EasingDirection.Out), goal)
	t:Play()
	return t
end

local function sound(file: string, volume: number): Sound
	return make("Sound", SoundService, { SoundId = "rbxasset://sounds/" .. file, Volume = volume })
end
local ping, click = sound("electronicpingshort.wav", 0.4), sound("clickfast.wav", 0.5)
-- Bouton vivant : grossit au survol, s'enfonce à l'appui
local function juicy(b: GuiButton)
	local scale = make("UIScale", b, {})
	for event, size in pairs({ MouseEnter = 1.04, MouseLeave = 1, MouseButton1Down = 0.94, MouseButton1Up = 1 }) do
		(b :: any)[event]:Connect(function()
			tween(scale, 0.1, { Scale = size })
		end)
	end
end
-- Fenêtre qui s'ouvre en rebondissant
local function pop(window: GuiObject)
	local scale = window:FindFirstChildOfClass("UIScale") or make("UIScale", window, {})
	scale.Scale = 0.88
	tween(scale, 0.22, { Scale = 1 }, Enum.EasingStyle.Back)
end

local muted = false
local function play(s: Sound, speed: number)
	if muted then
		return
	end
	s.PlaybackSpeed = speed
	s:Play()
end

-- Écran --------------------------------------------------------------------
local gui = make("ScreenGui", nil, { Name = "Jeu", ResetOnSpawn = false, ZIndexBehavior = Enum.ZIndexBehavior.Sibling })
local root = make("Frame", gui, { Name = "Root", Size = UDim2.fromScale(1, 1), BackgroundTransparency = 1 })
local rootScale = make("UIScale", root, {})

-- Haut, centre : argent, suspicion, puis l'objectif
local cashPill = frame(root, UDim2.new(0.5, 0, 0, 8), UDim2.fromOffset(300, 54), Vector2.new(0.5, 0), INK, 27)
outline(cashPill, GOLD, 4)
make("UIGradient", cashPill, { Rotation = 90, Color = ColorSequence.new(Color3.new(1, 1, 1), rgb(150, 190, 180)) })
local coin = frame(cashPill, UDim2.fromOffset(6, 6), UDim2.fromOffset(42, 42), Vector2.zero, GOLD, 21)
label(coin, 0, 0, 42, 42, "$", 30, INK, TITLE, Enum.TextXAlignment.Center)
local cashText = label(cashPill, 52, 2, 226, 50, "0 $", 36, GOLD, TITLE, Enum.TextXAlignment.Center)

local muteButton = make("TextButton", root, {
	Position = UDim2.new(0.5, 162, 0, 15), Size = UDim2.fromOffset(40, 40), BackgroundColor3 = INK, BorderSizePixel = 0,
	Text = "🔊", TextSize = 20, Font = BODY, TextColor3 = WHITE,
})
corner(muteButton, 20)
muteButton.Activated:Connect(function()
	muted = not muted
	muteButton.Text = if muted then "🔇" else "🔊"
end)

local heatBox = frame(root, UDim2.new(0.5, 0, 0, 69), UDim2.fromOffset(276, 26), Vector2.new(0.5, 0), INK, 13)
outline(heatBox, INK, 2)
local _, heatFill = bar(heatBox, 3, 3, 270, 20, GREEN)
local heatText = label(heatBox, 0, 0, 276, 26, "Suspicion 0 %", 14, WHITE, BODY, Enum.TextXAlignment.Center)
heatText.ZIndex = 5

local goalBox = frame(root, UDim2.new(0.5, 0, 0, 102), UDim2.fromOffset(500, 34), Vector2.new(0.5, 0), WHITE, 17)
outline(goalBox, INK, 3)
local goalTag = frame(goalBox, UDim2.fromOffset(4, 4), UDim2.fromOffset(38, 26), Vector2.zero, GOLD, 13)
label(goalTag, 0, 0, 38, 26, "🎯", 16, INK, BODY, Enum.TextXAlignment.Center)
local goalText = label(goalBox, 46, 0, 440, 34, "", 16, INK, BODY, Enum.TextXAlignment.Center)

-- Page d'accueil de l'ordinateur : le billet en cours, les missions, le cadeau et le résumé
local side = make("Frame", nil, { Name = "Accueil", Position = UDim2.fromOffset(180, 82), Size = UDim2.fromOffset(676, 480), BackgroundTransparency = 1 })
local sideScale = make("UIScale", side, {})
local card = frame(side, UDim2.fromOffset(4, 4), UDim2.fromOffset(256, 204), Vector2.zero, PANEL, 20)
local cardStroke = outline(card, SOFT, 4)
local billHolder = frame(card, UDim2.fromOffset(8, 8), UDim2.fromOffset(240, 110), Vector2.zero, INK, 10)
local uvButton = make("TextButton", card, {
	Position = UDim2.new(0, -14, 0, 86), Size = UDim2.fromOffset(46, 46), AnchorPoint = Vector2.new(0, 0),
	BackgroundColor3 = rgb(104, 88, 245), BorderSizePixel = 0, Text = "🔦", TextSize = 24, Font = BODY, TextColor3 = WHITE, ZIndex = 5,
})
corner(uvButton, 23)
chunky(uvButton)
local tierText = label(card, 38, 121, 210, 24, "", 18, WHITE, TITLE, Enum.TextXAlignment.Center)
local _, realismFill = bar(card, 10, 148, 236, 20, GOLD)
local realismText = label(card, 10, 148, 236, 20, "", 12, WHITE, BODY, Enum.TextXAlignment.Center)
realismText.ZIndex = 5
realismText.TextStrokeTransparency = 0.3
realismText.TextStrokeColor3 = INK
local valueText = label(card, 12, 176, 130, 20, "", 15, GREEN, BODY)
local rateText = label(card, 112, 176, 132, 20, "", 12, MUTED, BODY, Enum.TextXAlignment.Right)

local missionBox = frame(side, UDim2.fromOffset(276, 4), UDim2.fromOffset(396, 134), Vector2.zero, INK, 20)
local missionRows = {}
for i = 1, 3 do
	local y = 8 + (i - 1) * 40
	local back, fill = bar(missionBox, 8, y, 380, 38, SOFT)
	back.BackgroundColor3 = PANEL
	local text = label(back, 14, 0, 250, 38, "", 15, WHITE, BODY)
	local reward = label(back, 250, 0, 116, 38, "", 15, GOLD, BODY, Enum.TextXAlignment.Right)
	text.ZIndex, reward.ZIndex = 5, 5
	missionRows[i] = { text = text, reward = reward, fill = fill }
end
local giftButton = make("TextButton", side, {
	Position = UDim2.fromOffset(276, 150), Size = UDim2.fromOffset(396, 58), BackgroundColor3 = rgb(255, 150, 176), BorderSizePixel = 0,
	Text = "", TextSize = 19, Font = TITLE, TextColor3 = INK,
})
corner(giftButton, 18)
chunky(giftButton)
giftButton.Activated:Connect(function()
	remotes.Buy:FireServer("cadeau")
end)
-- six informations en deux lignes de trois
local infoTexts = {}
for i = 1, 6 do
	local box = frame(side, UDim2.fromOffset(4 + ((i - 1) % 3) * 226, 222 + ((i - 1) // 3) * 82), UDim2.fromOffset(216, 72), Vector2.zero, INK, 16)
	local name = label(box, 14, 8, 190, 20, "", 14, MUTED, BODY)
	infoTexts[i] = { name = name, value = label(box, 14, 30, 190, 32, "", 20, WHITE, TITLE) }
end

local graphicsButton = make("TextButton", side, {
	Position = UDim2.fromOffset(4, 392), Size = UDim2.fromOffset(668, 50), BackgroundColor3 = rgb(110, 196, 255), BorderSizePixel = 0,
	Text = "", TextSize = 18, Font = TITLE, TextColor3 = INK,
})
corner(graphicsButton, 18)
chunky(graphicsButton)

-- Bas, centre : une seule barre avec les feuilles, l'encre, le sac et les livraisons
local dock = frame(root, UDim2.new(0.5, 0, 1, -12), UDim2.fromOffset(560, 60), Vector2.new(0.5, 1), PANEL, 22)
outline(dock, INK, 4)
local function chip(x: number, w: number): Frame
	return frame(dock, UDim2.fromOffset(x, 8), UDim2.fromOffset(w, 44), Vector2.zero, INK, 15)
end
-- pastille : un mot, puis la valeur
local function stat(x: number, w: number, icon: string, name: string, color: Color3): TextLabel
	local c = chip(x, w)
	local tile = frame(c, UDim2.fromOffset(5, 5), UDim2.fromOffset(34, 34), Vector2.zero, color, 11)
	label(tile, 0, 0, 34, 34, icon, 19, WHITE, BODY, Enum.TextXAlignment.Center)
	label(c, 46, 4, w - 48, 15, name, 11, MUTED, BODY)
	return label(c, 46, 18, w - 48, 22, "", 18, WHITE, TITLE)
end
local sheetText = stat(8, 112, "📄", "FEUILLES", rgb(240, 196, 92))
local inkText = stat(126, 112, "🎨", "ENCRE", rgb(226, 84, 122))
local bagBack, bagFill = bar(dock, 244, 8, 256, 44, rgb(46, 132, 88))
local bagText = label(bagBack, 14, 0, 228, 44, "", 18, WHITE, TITLE)
local bagValue = label(bagBack, 14, 0, 228, 44, "", 15, GOLD, BODY, Enum.TextXAlignment.Right)
bagText.ZIndex, bagValue.ZIndex = 5, 5
local truckBox = chip(506, 102)
local truckText = label(truckBox, 0, 2, 102, 22, "", 15, WHITE, TITLE, Enum.TextXAlignment.Center)
local truckTime = label(truckBox, 0, 21, 102, 20, "", 13, GOLD, BODY, Enum.TextXAlignment.Center)

-- Gauche : seulement le téléphone et la trottinette, le reste est dans l'ordinateur
local menu = make("Frame", root, { Name = "Menu", Position = UDim2.new(0, 14, 0.5, 0), Size = UDim2.fromOffset(80, 256), AnchorPoint = Vector2.new(0, 0.5), BackgroundTransparency = 1 })
local function menuButton(column: number, row: number, icon: string, name: string, color: Color3): (TextButton, Frame, TextLabel, TextLabel, TextLabel)
	local b = make("TextButton", menu, {
		Position = UDim2.fromOffset(column * 88, row * 88), Size = UDim2.fromOffset(80, 80),
		BackgroundColor3 = color, BorderSizePixel = 0, Text = "", AutoButtonColor = true,
	})
	corner(b, 24)
	chunky(b)
	local face = label(b, 0, 5, 80, 40, icon, 33, WHITE, BODY, Enum.TextXAlignment.Center)
	local caption = label(b, 0, 44, 80, 22, name, 15, INK, TITLE, Enum.TextXAlignment.Center)
	local dot = frame(b, UDim2.new(1, -6, 0, 6), UDim2.fromOffset(32, 32), Vector2.new(0.5, 0.5), RED, 16)
	outline(dot, INK, 3)
	local count = label(dot, 0, 0, 32, 32, "", 18, WHITE, TITLE, Enum.TextXAlignment.Center)
	dot.Visible = false
	juicy(b)
	if UserInputService.KeyboardEnabled then
		local key = frame(b, UDim2.fromOffset(-4, 4), UDim2.fromOffset(24, 24), Vector2.zero, INK, 8)
		label(key, 0, 0, 24, 24, ({ "T", "V", "M" })[row + 1], 14, WHITE, TITLE, Enum.TextXAlignment.Center)
	end
	return b, dot, count, caption, face
end
local phoneButton, phoneBadge, phoneBadgeText = menuButton(0, 0, "📱", "OFFRES", rgb(178, 150, 255))
local rideButton, _, _, rideCaption, rideIcon = menuButton(0, 1, "🛴", "ROULER", rgb(150, 224, 212))
local mapButton = menuButton(0, 2, "🗺️", "CARTE", rgb(255, 206, 110))
local rideOwned = false
rideButton.Activated:Connect(function()
	remotes.Buy:FireServer(if rideOwned then "rouler" else "trottinette") -- premier appui : l'acheter
end)

-- État reçu du serveur ---------------------------------------------------------
type State = {
	missions: { { kind: string, goal: number, done: number, reward: number } }, gold: number, sheets: number, ink: number, orders: { any }, layout: any, rush: number?, offers: { any }, deal: any,
	cash: number, stock: number, bag: number, heat: number, rebirths: number, levels: { [string]: number },
	tired: { number }, wanted: number, broken: boolean, fixAt: number?, paint: number, stats: { [string]: number }, trophies: { [string]: number }, night: boolean, riding: boolean, found: { number }, race: { gate: number, at: number }?, raceBest: number, tills: { [string]: number },
	buffs: { [string]: number }, clothes: { [string]: number }, crowd: number, fame: number, giftAt: number?,
	raid: number?, saving: boolean, plot: number, tutorial: number,
}
local state: State? = nil

-- Téléphone ------------------------------------------------------------------
local phone = frame(root, UDim2.new(1, -14, 0.5, 0), UDim2.fromOffset(330, 600), Vector2.new(1, 0.5), rgb(14, 14, 20), 38)
phone.Visible = false
phone.Active = true
phone.ZIndex = 25
outline(phone, rgb(84, 88, 110), 4)
local screen = frame(phone, UDim2.fromOffset(10, 10), UDim2.fromOffset(310, 580), Vector2.zero, PANEL, 30)
frame(screen, UDim2.new(0.5, 0, 0, 8), UDim2.fromOffset(90, 14), Vector2.new(0.5, 0), rgb(14, 14, 20), 7)
label(screen, 18, 28, 220, 32, "Messages", 27, WHITE, TITLE)
local phoneClose = make("TextButton", screen, {
	Position = UDim2.new(1, -12, 0, 26), Size = UDim2.fromOffset(40, 36), AnchorPoint = Vector2.new(1, 0),
	BackgroundColor3 = RED, BorderSizePixel = 0, Text = "X", TextSize = 20, Font = TITLE, TextColor3 = WHITE,
})
corner(phoneClose, 12)
local phoneEmpty = label(screen, 15, 220, 280, 120, "💤\n\nPas de message.\nLes contrebandiers vont t'écrire.", 15, MUTED, BODY, Enum.TextXAlignment.Center)

local function phoneAction(parent: Instance, x: number, w: number, str: string, color: Color3, action: () -> ()): TextButton
	local b = make("TextButton", parent, {
		Position = UDim2.fromOffset(x, 126), Size = UDim2.fromOffset(w, 34), BackgroundColor3 = color, BorderSizePixel = 0,
		Text = str, TextSize = 16, Font = TITLE, TextColor3 = INK,
	})
	corner(b, 10)
	juicy(b)
	b.Activated:Connect(function()
		play(click, 1)
		action()
	end)
	return b
end

local offerCards = {}
for i = 1, 3 do
	local c = frame(screen, UDim2.fromOffset(11, 70 + (i - 1) * 168), UDim2.fromOffset(288, 162), Vector2.zero, INK, 16)
	c.Visible = false
	local avatar = frame(c, UDim2.fromOffset(10, 9), UDim2.fromOffset(42, 42), Vector2.zero, SOFT, 21)
	local face = label(avatar, 0, 0, 42, 42, "", 25, WHITE, BODY, Enum.TextXAlignment.Center)
	local card: { [string]: any } = { id = 0 }
	card.frame, card.avatar, card.face = c, avatar, face
	card.name = label(c, 60, 8, 150, 22, "", 17, WHITE, TITLE)
	card.trust = label(c, 170, 8, 108, 22, "", 13, GREEN, BODY, Enum.TextXAlignment.Right)
	card.line = label(c, 60, 30, 218, 18, "", 13, MUTED, BODY)
	card.want = label(c, 12, 58, 266, 20, "", 14, WHITE, BODY)
	card.place = label(c, 12, 78, 266, 20, "", 13, MUTED, BODY)
	card.price = label(c, 12, 98, 190, 26, "", 21, GREEN, TITLE)
	card.time = label(c, 190, 100, 88, 22, "", 14, GOLD, BODY, Enum.TextXAlignment.Right)
	card.accept = phoneAction(c, 10, 112, "Accepter", GREEN, function()
		remotes.Phone:FireServer("accepter", card.id)
	end)
	card.haggle = phoneAction(c, 128, 100, "Négocier", GOLD, function()
		remotes.Phone:FireServer("negocier", card.id)
	end)
	card.refuse = phoneAction(c, 234, 44, "X", RED, function()
		remotes.Phone:FireServer("refuser", card.id)
	end)
	card.cancel = phoneAction(c, 10, 268, "Annuler le contrat", RED, function()
		remotes.Phone:FireServer("annuler")
	end)
	offerCards[i] = card
end

local TRUST_COLORS = { RED, GOLD, GREEN }
local function fillCard(card: { [string]: any }, o: any, active: boolean)
	local contact = Config.Contacts[o.contact]
	card.id, card.ends = o.id, o.ends
	card.frame.Visible = true
	card.avatar.BackgroundColor3 = contact.color
	card.face.Text = contact.icon
	card.name.Text = contact.name
	card.trust.Text = Config.Trust[o.trust].label
	card.trust.TextColor3 = TRUST_COLORS[o.trust]
	card.line.Text = if active then "Contrat en cours" else Config.OfferLines[o.line]
	card.want.Text = `💵 Veut {o.count} billets`
	card.place.Text = `📍 {Config.DealSpots[o.spot].name}`
	card.price.Text = "+" .. Config.money(o.price)
	card.accept.Visible = not active
	card.haggle.Visible = not active and not o.haggled
	card.refuse.Visible = not active
	card.cancel.Visible = active
end

local function renderPhone(offers: { any }, deal: any)
	for i, card in ipairs(offerCards) do
		local o = if deal then (if i == 1 then deal else nil) else offers[i]
		if o then
			fillCard(card, o, deal ~= nil)
		else
			card.frame.Visible = false
		end
	end
	phoneEmpty.Visible = not deal and #offers == 0
	phoneBadge.Visible = not deal and #offers > 0
	phoneBadgeText.Text = tostring(#offers)
end

local function clockText(ends: number): string
	local left = math.max(0, math.ceil(ends - workspace:GetServerTimeNow()))
	return string.format("%d:%02d", left // 60, left % 60)
end

-- Atelier (boutique) -------------------------------------------------------
-- voile sombre derrière les grandes fenêtres
local dim = make("Frame", root, { Name = "Voile", Size = UDim2.fromScale(1, 1), BackgroundColor3 = rgb(4, 14, 16), BackgroundTransparency = 0.45, BorderSizePixel = 0, Visible = false, ZIndex = 19 })
local magasin: any = nil -- magasins et fontaine, créé plus bas
local function closeMap()
	if magasin then
		magasin.close()
	end
	local open = root:FindFirstChild("Carte") :: Frame?
	if open and open.Visible then
		open.Visible, dim.Visible = false, false
	end
end
local shop = frame(root, UDim2.fromScale(0.5, 0.5), UDim2.fromOffset(860, 616), Vector2.new(0.5, 0.5), PANEL, 24)
shop.Name = "Bureau"
shop.Visible = false
shop.Active = true
shop.ZIndex = 20
outline(shop, rgb(30, 32, 40), 10) -- le cadre de l'écran
local header = frame(shop, UDim2.fromOffset(0, 0), UDim2.new(1, 0, 0, 64), Vector2.zero, INK, 24)
make("Frame", header, { Position = UDim2.new(0, 0, 1, -24), Size = UDim2.new(1, 0, 0, 24), BackgroundColor3 = INK, BorderSizePixel = 0 }) -- bas droit
make("Frame", header, { Position = UDim2.new(0, 0, 1, 0), Size = UDim2.new(1, 0, 0, 4), BackgroundColor3 = GOLD, BorderSizePixel = 0 })
local shopIcon = frame(header, UDim2.fromOffset(14, 10), UDim2.fromOffset(44, 44), Vector2.zero, GOLD, 14)
local shopIconText = label(shopIcon, 0, 0, 44, 44, "", 26, INK, BODY, Enum.TextXAlignment.Center)
side.Parent = shop
local shopTitle = label(header, 72, 8, 420, 48, "", 27, WHITE, TITLE)
local purse = frame(header, UDim2.new(1, -72, 0, 11), UDim2.fromOffset(190, 42), Vector2.new(1, 0), PANEL, 21)
outline(purse, GOLD, 2)
local purseText = label(purse, 8, 0, 174, 42, "0 $", 23, GOLD, TITLE, Enum.TextXAlignment.Center)
local closeButton = make("TextButton", header, {
	Position = UDim2.new(1, -14, 0, 10), Size = UDim2.fromOffset(44, 44), AnchorPoint = Vector2.new(1, 0),
	BackgroundColor3 = RED, BorderSizePixel = 0, Text = "X", TextSize = 24, Font = TITLE, TextColor3 = WHITE,
})
corner(closeButton, 14)
juicy(closeButton)
local list = make("ScrollingFrame", shop, {
	Position = UDim2.fromOffset(180, 82), Size = UDim2.new(1, -188, 1, -94), BackgroundTransparency = 1, BorderSizePixel = 0,
	ScrollBarThickness = 8, ScrollBarImageColor3 = GOLD, CanvasSize = UDim2.new(),
	AutomaticCanvasSize = Enum.AutomaticSize.Y, ScrollingDirection = Enum.ScrollingDirection.Y,
})
make("UIPadding", list, { PaddingLeft = UDim.new(0, 3), PaddingTop = UDim.new(0, 3), PaddingBottom = UDim.new(0, 6) }) -- place des contours
local grid = make("UIGridLayout", list, {
	CellSize = UDim2.fromOffset(220, 168), CellPadding = UDim2.fromOffset(8, 8), SortOrder = Enum.SortOrder.LayoutOrder,
})

-- Une ligne = une chose à acheter. update(state) renvoie vrai si on peut se l'offrir.
type Row = { tab: string, frame: Frame, update: (any) -> boolean }
local rows: { Row } = {}
local TABS = {
	{ id = "accueil", icon = "🏠", name = "Accueil", title = "Bloxie OS" },
	{ id = "materiel", icon = "🔧", name = "Matériel", title = "Commande ton matériel" },
	{ id = "fournitures", icon = "📦", name = "Stock", title = "Commande tes fournitures" },
	{ id = "equipe", icon = "👷", name = "Équipe", title = "Équipe et commerces" },
	{ id = "succes", icon = "🏆", name = "Succès", title = "Succès et codes promo" },
	{ id = "talents", icon = "🧬", name = "Talents", title = "Talents permanents" },
	{ id = "robux", icon = "👑", name = "Boutique", title = "Pass et packs d'argent" },
}
local currentTab = "accueil"

local function orderOf(s: any, id: string): any
	for _, o in ipairs(s.orders) do
		if o.id == id then
			return o
		end
	end
	return nil
end

local function addRow(tab: string, id: string, icon: string, color: Color3, steps: number, onClick: () -> ())
	local row = make("Frame", list, { Name = id, LayoutOrder = #rows + 1, BackgroundColor3 = INK, BorderSizePixel = 0, Visible = tab == currentTab })
	corner(row, 18)
	local edge = outline(row, SOFT, 2)
	local band = frame(row, UDim2.fromOffset(0, 0), UDim2.new(1, 0, 0, 57), Vector2.zero, color, 18) -- bandeau de la couleur de l'objet
	band.BackgroundTransparency = 0.78
	local badgeBox = frame(row, UDim2.fromOffset(8, 7), UDim2.fromOffset(44, 44), Vector2.zero, color, 14)
	label(badgeBox, 0, 0, 44, 44, icon, 26, WHITE, BODY, Enum.TextXAlignment.Center)
	local parts = {
		name = label(row, 62, 5, 0, 48, "", 17, WHITE, TITLE),
		now = label(row, 12, 61, 0, 18, "", 13, MUTED, BODY),
		nextUp = label(row, 12, 79, 0, 18, "", 13, GREEN, BODY),
		pips = {},
	}
	parts.name.Size = UDim2.new(1, -70, 0, 48)
	parts.name.TextWrapped = true
	parts.now.Size = UDim2.new(1, -20, 0, 18)
	parts.nextUp.Size = UDim2.new(1, -20, 0, 18)
	for i = 1, steps do
		parts.pips[i] = frame(row, UDim2.new((i - 1) / steps, 10 - (i - 1) * 20 / steps, 0, 102), UDim2.new(1 / steps, -20 / steps - 4, 0, 9), Vector2.zero, SOFT, 4)
	end
	local button = make("TextButton", row, {
		Position = UDim2.new(0, 9, 1, -9), Size = UDim2.new(1, -18, 0, 40), AnchorPoint = Vector2.new(0, 1),
		BackgroundColor3 = GREEN, BorderSizePixel = 0, Text = "", TextSize = 16, Font = TITLE, TextColor3 = INK,
	})
	corner(button, 13)
	chunky(button)
	juicy(button)
	button.Activated:Connect(function()
		play(click, 1)
		onClick()
	end)
	local function paint(str: string, back: Color3, front: Color3)
		local flat = string.gsub(str, "\n", " ")
		button.Text = flat
		button.BackgroundColor3 = back
		button.TextColor3 = front
		edge.Color = if back == GREEN then GREEN elseif back == GOLD then GOLD else SOFT -- vert : achetable
	end
	local function setPips(level: number)
		for i, pip in ipairs(parts.pips) do
			pip.BackgroundColor3 = if i <= level then color else SOFT
		end
	end
	-- prix, verrou ou livraison en cours ; renvoie vrai si achetable
	local function offer(s: any, cost: number?, blocked: string?, verb: string): boolean
		local o = orderOf(s, id)
		if o then
			paint(if o.carried then "🔧 À\ninstaller" elseif o.ready then "📦 Devant\nla base" else "🚚 En\nroute", SOFT, GOLD)
		elseif not cost then
			paint("MAX", GOLD, INK)
		elseif blocked then
			paint(if string.sub(blocked, 1, 4) == "Base" then `🔒 {blocked}` else `🔒 Base {blocked}`, SOFT, MUTED)
		else
			local can = s.cash >= cost
			paint(`{verb}\n{Config.money(cost)}`, if can then GREEN else SOFT, if can then INK else MUTED)
			return can
		end
		return false
	end
	return row, parts, paint, setPips, offer
end

local function buyer(id: string): () -> ()
	return function()
		remotes.Buy:FireServer(id)
	end
end

local baseNames = {}
for i, base in ipairs(Config.Bases) do
	baseNames[i] = base.name
end
local shopLines = { { id = "base", title = "Base", icon = "🏠", color = rgb(245, 170, 60), names = baseNames } }
for _, line in ipairs(Config.Lines) do
	table.insert(shopLines, line)
end
for _, line in ipairs(shopLines) do
	local row, parts, _, setPips, offer = addRow("materiel", line.id, line.icon, line.color, Config.maxLevel(line.id), buyer(line.id))
	table.insert(rows, { tab = "materiel", frame = row, update = function(s)
		local level = s.levels[line.id]
		local cost = Config.cost(line.id, level, s.rebirths)
		local name = line.names[level + 1]
		parts.name.Text = if name == "Aucun" or name == "Personne" then line.title else name
		parts.now.Text = Config.effect(line.id, level)
		parts.nextUp.Text = if cost then `> {Config.effect(line.id, level + 1)}` else ""
		setPips(level)
		return offer(s, cost, Config.blockedBy(line.id, level, s.levels.base), if line.id == "base" then "Acheter" else "Commander")
	end })
end
for _, c in ipairs({
	{ "materiel", "imprimantes", rgb(74, 144, 226), "Commander" }, { "materiel", "reglages", rgb(240, 150, 90), "Régler" }, { "materiel", "trottinette", rgb(80, 190, 175), "Acheter" }, { "equipe", "imprimeurs", rgb(60, 110, 190), "Embaucher" },
	{ "equipe", "magasinier", rgb(80, 160, 100), "Embaucher" }, { "equipe", "guetteurs", rgb(130, 100, 190), "Embaucher" },
}) do
	local tab, id = c[1] :: string, c[2] :: string
	local info = Config.Counters[id]
	local row, parts, _, setPips, offer = addRow(tab, id, info.icon, c[3] :: Color3, if id == "reglages" then 0 else Config.maxLevel(id), buyer(id))
	table.insert(rows, { tab = tab, frame = row, update = function(s)
		local level = s.levels[id]
		local cost = Config.cost(id, level, s.rebirths)
		parts.name.Text = info.title
		parts.now.Text = if tab == "equipe" and level > 0 and s.levels.greve > 0 then "💤 En grève, paie les salaires" else Config.effect(id, level)
		parts.nextUp.Text = if cost then `> {Config.effect(id, level + 1)}` else ""
		setPips(level)
		return offer(s, cost, Config.blockedBy(id, level, s.levels.base), c[4] :: string)
	end })
end
for _, talent in ipairs(Config.Talents) do
	local row, parts, paint, setPips = addRow("talents", talent.key, talent.icon, rgb(178, 150, 255), Config.TALENT_MAX, buyer("talent:" .. talent.key))
	table.insert(rows, { tab = "talents", frame = row, update = function(s)
		local level = s.levels[talent.key]
		parts.name.Text = talent.name
		parts.now.Text = if level > 0 then Config.talentText(talent, level) else "Pas encore appris"
		parts.nextUp.Text = if level < Config.TALENT_MAX then `> {Config.talentText(talent, level + 1)}` else ""
		setPips(level)
		if level >= Config.TALENT_MAX then
			paint("MAX", GOLD, INK)
		elseif Config.talentPoints(s.levels, s.rebirths) > 0 then
			paint("Apprendre (1 point)", GREEN, INK)
		else
			paint("1 point requis", SOFT, MUTED)
		end
		return false
	end })
end
do -- peinture
	local row, parts, paint = addRow("materiel", "peinture", "🖌️", rgb(230, 140, 175), 0, buyer("peinture"))
	table.insert(rows, { tab = "materiel", frame = row, update = function(s)
		local current = Config.Paints[s.paint]
		parts.name.Text = "Peinture"
		parts.now.Text = `Murs : {current.name}`
		parts.nextUp.Text = "La couleur or est réservée aux VIP"
		paint("Changer, gratuit", current.color or GREEN, if current.name == "Noir" then WHITE else INK)
		return false
	end })
end
local trophyReady = 0
for _, trophy in ipairs(Config.Trophies) do
	local kind = trophy.kind
	local row, parts, paint, setPips = addRow("succes", kind, trophy.icon, rgb(214, 160, 40), #trophy.goals, buyer("succes:" .. kind))
	table.insert(rows, { tab = "succes", frame = row, update = function(s)
		local claimed, count = s.trophies[kind] or 0, s.stats[kind] or 0
		local goal = trophy.goals[claimed + 1]
		parts.name.Text = trophy.name
		parts.now.Text = `{Config.format(count)} {trophy.text}`
		setPips(claimed)
		if not goal then
			parts.nextUp.Text = "Bravo !"
			paint("TERMINÉ", GOLD, INK)
			return false
		end
		parts.nextUp.Text = `Objectif : {Config.format(goal)}`
		local reward = Config.money(Config.TrophyRewards[claimed + 1] * Config.cargo(s.levels, s.rebirths))
		local ready = count >= goal
		if ready then
			trophyReady += 1
		end
		paint(if ready then `Prendre {reward}` else reward, if ready then GREEN else SOFT, if ready then INK else MUTED)
		return false
	end })
end
do -- code promo
	local box: TextBox
	local row, parts, paint = addRow("succes", "code", "🎟️", rgb(110, 196, 255), 0, function()
		if box.Text ~= "" then
			remotes.Buy:FireServer("code:" .. box.Text)
			box.Text = ""
		end
	end)
	parts.name.Text = "Code promo"
	box = make("TextBox", row, {
		Name = "Code", Position = UDim2.fromOffset(9, 64), Size = UDim2.new(1, -18, 0, 40), BackgroundColor3 = WHITE, BorderSizePixel = 0,
		Text = "", PlaceholderText = "Écris ton code", TextSize = 16, Font = BODY, TextColor3 = INK, ClearTextOnFocus = false,
	})
	corner(box, 12)
	paint("Valider", GREEN, INK)
	table.insert(rows, { tab = "succes", frame = row, update = function()
		return false
	end })
end
local mapFronts: { [string]: TextLabel } = {}
for _, front in ipairs(Config.Fronts) do
	local id = front.id
	local info = Config.Counters[id]
	local row, parts, _, setPips, offer = addRow("equipe", id, info.icon, front.color, Config.maxLevel(id), buyer(id))
	table.insert(rows, { tab = "equipe", frame = row, update = function(s)
		local level = s.levels[id]
		local cost = Config.cost(id, level, s.rebirths)
		local rate = Config.frontRate(front, level, s.rebirths)
		parts.name.Text = info.title
		parts.now.Text = if level > 0 then `Caisse {Config.money(math.floor(s.tills[id]))} / {Config.money(rate * Config.TILL_MINUTES)}` else "Rapporte tout seul, dans la vallée"
		parts.nextUp.Text = if cost then `> {Config.money(Config.frontRate(front, level + 1, s.rebirths))}/min` else `{Config.money(rate)}/min`
		setPips(level)
		return offer(s, cost, Config.blockedBy(id, level, s.levels.base), if level > 0 then "Agrandir" else "Acheter")
	end })
end
do -- salaires
	local row, parts, paint = addRow("equipe", "salaires", "💸", rgb(220, 160, 60), 0, function() end)
	table.insert(rows, { tab = "equipe", frame = row, update = function(s)
		local count = Config.workers(s.levels)
		parts.name.Text = "Salaires"
		parts.now.Text = if count > 0 then `{count} employés à payer` else "Personne à payer"
		parts.nextUp.Text = if s.levels.base < 2 then "Embauche dès l'entrepôt" else "Payés chaque minute"
		paint(`{Config.money(math.floor(count * Config.cargo(s.levels, s.rebirths) * Config.WAGE))}\n/ min`, SOFT, WHITE)
		return false
	end })
end
for _, id in ipairs({ "feuilles", "cartouches" }) do
	local info = Config.Supplies[id]
	local row, parts, paint, _, offer = addRow("fournitures", id, info.icon, if id == "feuilles" then rgb(240, 196, 92) else rgb(226, 84, 122), 0, buyer(id))
	table.insert(rows, { tab = "fournitures", frame = row, update = function(s)
		local quantity, price = Config.pack(id, s.levels, s.rebirths)
		local have = if id == "feuilles" then s.sheets else s.ink
		parts.name.Text = `{info.title} : {have}`
		parts.now.Text = "1 par billet imprimé"
		parts.nextUp.Text = `Paquet de {quantity}`
		if have + quantity > quantity * Config.PACKS_MAX and not orderOf(s, id) then
			paint("Réserve\npleine", SOFT, MUTED)
			return false
		end
		offer(s, price, nil, "Commander")
		return false
	end })
end
local prices: { [string]: string } = {}
local function robuxRow(item: any, kind: string, describe: (any) -> string)
	local row, parts, paint = addRow("robux", item.key, item.icon, rgb(214, 160, 40), 0, function()
		if item.id == 0 then
			remotes.Buy:FireServer("robux:" .. item.key)
		elseif kind == "pass" then
			if state and (state :: any).levels[item.key] > 0 then
				return
			end
			MarketplaceService:PromptGamePassPurchase(player, item.id)
		else
			MarketplaceService:PromptProductPurchase(player, item.id)
		end
	end)
	if item.id > 0 then
		task.spawn(function()
			local ok, info = pcall(function()
				return MarketplaceService:GetProductInfo(item.id, if kind == "pass" then Enum.InfoType.GamePass else Enum.InfoType.Product)
			end)
			if ok and info and info.PriceInRobux then
				prices[item.key] = `{info.PriceInRobux} R$`
			end
		end)
	end
	table.insert(rows, { tab = "robux", frame = row, update = function(s)
		parts.name.Text = item.name
		parts.now.Text = describe(s)
		parts.now.Size = UDim2.new(1, -20, 0, 52)
		parts.now.TextWrapped = true
		parts.now.TextYAlignment = Enum.TextYAlignment.Top
		if kind == "pass" and s.levels[item.key] > 0 then
			paint("ACTIF", GOLD, INK)
		elseif item.id == 0 then
			paint(if RunService:IsStudio() then "Tester" else "Bientôt", SOFT, WHITE)
		else
			paint(prices[item.key] or "Acheter", GREEN, INK)
		end
		return false
	end })
end
for _, pass in ipairs(Config.Passes) do
	robuxRow(pass, "pass", function()
		return pass.desc
	end)
end
for _, product in ipairs(Config.Products) do
	robuxRow(product, "produit", function(s)
		return `{Config.money(product.cargos * Config.cargo(s.levels, s.rebirths))} tout de suite`
	end)
end

local tabBar = frame(shop, UDim2.fromOffset(12, 82), UDim2.new(0, 156, 1, -94), Vector2.zero, INK, 20)
local tabButtons = {}
local function showTab(id: string)
	currentTab = id
	for _, tab in ipairs(TABS) do
		if tab.id == id then
			shopTitle.Text = if id == "talents" and state then `Rang : {Config.rank((state :: any).rebirths)}` else tab.title
			shopIconText.Text = tab.icon
		end
	end
	for key, b in pairs(tabButtons) do
		b.button.BackgroundColor3 = if key == id then GOLD else PANEL
		b.name.TextColor3 = if key == id then INK else WHITE
	end
	for _, row in ipairs(rows) do
		row.frame.Visible = row.tab == id
	end
	list.CanvasPosition = Vector2.zero
	list.Visible = id ~= "accueil"
	side.Visible = id == "accueil"
end
for i, tab in ipairs(TABS) do
	local b = make("TextButton", tabBar, {
		Name = "Onglet_" .. tab.id, Position = UDim2.fromOffset(8, 8 + (i - 1) * 72), Size = UDim2.fromOffset(140, 64),
		BackgroundColor3 = PANEL, BorderSizePixel = 0, Text = "",
	})
	corner(b, 15)
	juicy(b)
	label(b, 6, 0, 40, 64, tab.icon, 26, WHITE, BODY, Enum.TextXAlignment.Center)
	local name = label(b, 48, 0, 90, 64, tab.name, 17, WHITE, TITLE)
	local dot = frame(b, UDim2.new(1, -8, 0, 8), UDim2.fromOffset(28, 24), Vector2.new(0.5, 0.5), RED, 12)
	dot.Visible = false
	outline(dot, INK, 2)
	local count = label(dot, 0, 0, 28, 24, "", 14, WHITE, TITLE, Enum.TextXAlignment.Center)
	b.Activated:Connect(function()
		play(click, 1.1)
		showTab(tab.id)
	end)
	tabButtons[tab.id] = { button = b, name = name, dot = dot, count = count }
end
local function tabCount(id: string, n: number)
	tabButtons[id].dot.Visible = n > 0
	tabButtons[id].count.Text = if n > 9 then "9+" else tostring(n)
end
showTab("accueil")

local function togglePhone(open: boolean?)
	local show = if open == nil then not phone.Visible else open
	if show == phone.Visible then
		return
	end
	phone.Visible = show
	if show then
		pop(phone)
		shop.Visible, dim.Visible = false, false
		closeMap()
	end
	play(click, if show then 1.3 else 0.9)
end
phoneButton.Activated:Connect(function()
	togglePhone()
end)
phoneClose.Activated:Connect(function()
	togglePhone(false)
end)

-- L'ordinateur est dans la base : il faut être devant pour s'en servir
local function atComputer(): boolean
	local s = state :: any
	local character = player.Character
	local hrp = character and character:FindFirstChild("HumanoidRootPart") :: BasePart?
	local model = s and plotsFolder:FindFirstChild("Entrepot" .. s.plot)
	if not hrp or not model then
		return false
	end
	local here = model:GetAttribute("CF"):PointToObjectSpace(hrp.CFrame.Position)
	return (Vector3.new(here.X, 0, here.Z) - Vector3.new(Config.Computer[1], 0, Config.Computer[2])).Magnitude < Config.COMPUTER_RANGE
end

local function toggleShop(open: boolean?)
	local show = if open == nil then not shop.Visible else open
	if show == shop.Visible then
		return
	end
	if show and not atComputer() then
		return
	end
	if show then
		closeMap()
	end
	shop.Visible, dim.Visible = show, show
	if show then
		pop(shop)
		phone.Visible = false
	end
	play(click, if show then 1.2 else 0.9)
end
closeButton.Activated:Connect(function()
	toggleShop(false)
end)
UserInputService.InputBegan:Connect(function(input, processed)
	if not processed and input.KeyCode == Enum.KeyCode.F then
		toggleShop()
	elseif not processed and input.KeyCode == Enum.KeyCode.T then
		togglePhone()
	elseif not processed and input.KeyCode == Enum.KeyCode.V then
		remotes.Buy:FireServer("rouler")
	end
end)

local movers: { Model } = {} -- police et réparateurs, suivis à chaque image

-- Carte de la vallée. Dessinée à la première ouverture ; toucher la carte pose un repère.
local worldMap = { marker = nil :: Vector3?, update = nil :: any }
do
	local MAP_W, MAP_H = 1400, 1320 -- studs visibles
	local MAP = UDim2.fromOffset(594, 560)
	local mapPanel = frame(root, UDim2.fromScale(0.5, 0.5), UDim2.fromOffset(618, 626), Vector2.new(0.5, 0.5), PANEL, 26)
	mapPanel.Name = "Carte"
	mapPanel.Visible = false
	mapPanel.Active = true
	mapPanel.ZIndex = 30
	outline(mapPanel, INK, 5)
	label(mapPanel, 20, 10, 200, 36, "Carte", 26, GOLD, TITLE)
	local ingotText = label(mapPanel, 130, 10, 420, 36, "", 16, WHITE, BODY)
	local mapClose = make("TextButton", mapPanel, {
		Position = UDim2.new(1, -12, 0, 8), Size = UDim2.fromOffset(40, 38), AnchorPoint = Vector2.new(1, 0),
		BackgroundColor3 = RED, BorderSizePixel = 0, Text = "X", TextSize = 20, Font = TITLE, TextColor3 = WHITE,
	})
	corner(mapClose, 12)
	local mapArea = make("TextButton", mapPanel, {
		Position = UDim2.fromOffset(12, 54), Size = MAP, BackgroundColor3 = rgb(226, 234, 244), BorderSizePixel = 0, Text = "", AutoButtonColor = false, ClipsDescendants = true,
	})
	corner(mapArea, 18)
	local function onMap(x: number, z: number): UDim2
		return UDim2.fromScale(0.5 + x / MAP_W, 0.5 + z / MAP_H)
	end
	local function mapBox(x: number, z: number, w: number, d: number, color: Color3, radius: number, turn: number?): Frame
		local f = frame(mapArea, onMap(x, z), UDim2.fromScale(w / MAP_W, d / MAP_H), Vector2.new(0.5, 0.5), color, radius)
		f.Rotation = turn or 0
		return f
	end
	local function mapLine(a: Vector3, b: Vector3, width: number, color: Color3)
		local d = b - a
		mapBox((a.X + b.X) / 2, (a.Z + b.Z) / 2, d.Magnitude + width * 0.8, width, color, 3, math.deg(math.atan2(d.Z, d.X)))
	end
	local function mapIcon(icon: string, size: number): TextLabel
		return make("TextLabel", mapArea, {
			Size = UDim2.fromOffset(size + 8, size + 8), AnchorPoint = Vector2.new(0.5, 0.5), BackgroundTransparency = 1, Text = icon, TextSize = size, Font = BODY, TextColor3 = WHITE, ZIndex = 6,
		})
	end
	local function mapName(x: number, z: number, str: string)
		make("TextLabel", mapArea, {
			Position = onMap(x, z), Size = UDim2.fromOffset(130, 18), AnchorPoint = Vector2.new(0.5, 0.5), BackgroundTransparency = 1, Text = str, TextSize = 13, Font = TITLE,
			TextColor3 = WHITE, TextStrokeTransparency = 0.2, TextStrokeColor3 = INK, ZIndex = 5,
		})
	end
	local mapPins: { [string]: TextLabel } = {}
	local function drawMap()
		mapBox(0, 0, 1330, 1250, rgb(132, 138, 148), 120)
		mapBox(0, 0, 1240, 1160, rgb(112, 166, 88), 110)
		mapBox(192, -395, 130, 112, rgb(196, 168, 104), 6)
		for i = 1, #Config.Water do
			local a, b = Config.Water[i], Config.Water[i + 1]
			mapBox(a[1], a[2], a[3] * 2, a[3] * 2, rgb(74, 150, 214), 60)
			if b then
				mapLine(Vector3.new(a[1], 0, a[2]), Vector3.new(b[1], 0, b[2]), math.min(a[3], b[3]) * 2, rgb(74, 150, 214))
			end
		end
		mapBox(0, 0, 560, 206, rgb(188, 188, 196), 6)
		local road = rgb(70, 74, 88)
		for r in ipairs(Config.Roads) do
			local path = Config.roadPath(r, 34)
			for i = 1, #path - 1 do
				mapLine(path[i], path[i + 1], 15, road)
			end
		end
		for _, z in ipairs({ -90, 0, 90 }) do
			mapBox(0, z, 540, 18, road, 2)
		end
		for _, x in ipairs(Config.CrossStreets) do
			mapBox(x, 0, 14, 180, road, 2)
		end
		for _, spot in ipairs(Config.PlotSpots) do
			mapBox(spot.X, spot.Z + math.sign(spot.Z) * 14, 50, 50, rgb(150, 104, 84), 5)
		end
		mapName(0, -215, "CENTRE-VILLE")
		mapName(-430, -330, "LAC")
		mapName(-500, -118, "VIEUX VILLAGE")
		mapName(60, 420, "LOTISSEMENT")
		mapName(210, -395, "FERME")
		for i, spot in ipairs(Config.BuyerSpots) do
			mapIcon("💰", 17).Position = onMap(spot.X, spot.Z)
		end
		for _, shop in ipairs(Config.Shops) do
			mapIcon(shop.icon, 18).Position = onMap(shop.pos.X, shop.pos.Z)
		end
		mapIcon("⛲", 18).Position = onMap(0, 0)
		for _, front in ipairs(Config.Fronts) do
			mapFronts[front.id] = mapIcon(Config.Counters[front.id].icon, 22)
			mapFronts[front.id].Position = onMap(front.pos.X, front.pos.Z)
		end
		mapIcon("🏁", 20).Position = onMap(Config.raceGates()[1].X, Config.raceGates()[1].Z)
		mapIcon("✈️", 17).Position = onMap(Config.AirportSpot.X, Config.AirportSpot.Z)
		for _, pin in ipairs({ { "base", "🏠", 26 }, { "rdv", "📱", 26 }, { "mallette", "💼", 26 }, { "police", "🚓", 24 }, { "repere", "🚩", 26 }, { "moi", "🔵", 20 } }) do
			mapPins[pin[1] :: string] = mapIcon(pin[2] :: string, pin[3] :: number)
		end
	end
	function worldMap.update()
		local s = state :: any
		if not mapPanel.Visible or not s then
			return
		end
		local function pin(id: string, at: Vector3?)
			mapPins[id].Visible = at ~= nil
			if at then
				mapPins[id].Position = onMap(math.clamp(at.X, -690, 690), math.clamp(at.Z, -650, 650))
			end
		end
		local function place(name: string): Vector3?
			local m = workspace:FindFirstChild(name)
			local p = m and m:FindFirstChildWhichIsA("BasePart")
			return if p then p.CFrame.Position else nil
		end
		local hrp = player.Character and player.Character:FindFirstChild("HumanoidRootPart")
		pin("moi", if hrp then hrp.CFrame.Position else nil)
		pin("base", Config.PlotSpots[s.plot])
		pin("rdv", if s.deal then Config.dealFrame(s.deal.spot).Position else nil)
		pin("mallette", place("Mallette"))
		local chase: Vector3? = nil
		for _, m in ipairs(movers) do
			if s.raid and m:GetAttribute("Cible") == player.UserId then
				chase = m:GetPivot().Position
			end
		end
		pin("police", chase)
		pin("repere", worldMap.marker)
		for id, icon in pairs(mapFronts) do
			icon.TextTransparency = if s.levels[id] > 0 then 0 else 0.55 -- pas encore acheté : pâle
		end
		ingotText.Text = `🪙 Lingots cachés : {#s.found}/{#Config.Ingots}  (+{#s.found * 2} % de valeur)`
	end
	local function toggleMap(open: boolean?)
		local show = if open == nil then not mapPanel.Visible else open
		if show and not mapPins.moi then
			drawMap()
		end
		if show then
			magasin.close()
		end
		mapPanel.Visible, dim.Visible = show, show
		if show then
			pop(mapPanel)
			shop.Visible, phone.Visible = false, false
			worldMap.update()
		end
		play(click, if show then 1.2 else 0.9)
	end
	mapButton.Activated:Connect(function()
		toggleMap()
	end)
	mapClose.Activated:Connect(function()
		toggleMap(false)
	end)
	mapArea.Activated:Connect(function(input)
		if not input then
			return
		end
		local at = (Vector2.new(input.Position.X, input.Position.Y) - mapArea.AbsolutePosition) / mapArea.AbsoluteSize
		local spot = Vector3.new((at.X - 0.5) * MAP_W, 0, (at.Y - 0.5) * MAP_H)
		-- toucher le repère l'enlève
		worldMap.marker = if worldMap.marker and (worldMap.marker - spot).Magnitude < 40 then nil else spot
		play(click, 1.4)
		worldMap.update()
	end)
	UserInputService.InputBegan:Connect(function(input, processed)
		if not processed and input.KeyCode == Enum.KeyCode.M then
			toggleMap()
		end
	end)
end

-- Panne : appeler le réparateur, de n'importe où en ville
local fixerButton = make("TextButton", root, {
	Position = UDim2.new(0.5, 0, 0, 146), Size = UDim2.fromOffset(360, 48), AnchorPoint = Vector2.new(0.5, 0),
	BackgroundColor3 = rgb(255, 150, 70), BorderSizePixel = 0, Text = "", TextSize = 18, Font = TITLE, TextColor3 = INK, Visible = false,
})
corner(fixerButton, 16)
chunky(fixerButton)
local function callFixer()
	if fixerButton.Visible then
		play(click, 1.1)
		remotes.Buy:FireServer("reparateur")
	end
end
fixerButton.Activated:Connect(callFixer)
UserInputService.InputBegan:Connect(function(input, processed)
	if not processed and input.KeyCode == Enum.KeyCode.Q then
		callFixer()
	end
end)

-- Alerte police ------------------------------------------------------------
local raidLayer = make("Frame", root, { Size = UDim2.fromScale(1, 1), BackgroundTransparency = 1, Visible = false, ZIndex = 10 })
local raidEdges = {}
for i, e in ipairs({
	{ UDim2.fromScale(0, 0), UDim2.new(1, 0, 0, 12), Vector2.new(0, 0) },
	{ UDim2.fromScale(0, 1), UDim2.new(1, 0, 0, 12), Vector2.new(0, 1) },
	{ UDim2.fromScale(0, 0), UDim2.new(0, 12, 1, 0), Vector2.new(0, 0) },
	{ UDim2.fromScale(1, 0), UDim2.new(0, 12, 1, 0), Vector2.new(1, 0) },
}) do
	raidEdges[i] = make("Frame", raidLayer, { Position = e[1], Size = e[2], AnchorPoint = e[3], BackgroundColor3 = RED, BorderSizePixel = 0 })
end
local raidBox = frame(raidLayer, UDim2.new(0.5, 0, 0, 146), UDim2.fromOffset(440, 66), Vector2.new(0.5, 0), RED, 18)
local raidTitle = label(raidBox, 0, 4, 440, 34, "", 28, WHITE, TITLE, Enum.TextXAlignment.Center)
label(raidBox, 0, 38, 440, 20, "Cours jusqu'à ta base, suis la flèche", 15, WHITE, BODY, Enum.TextXAlignment.Center)

-- Messages -----------------------------------------------------------------
local toastList = make("Frame", root, {
	Position = UDim2.new(0.5, 0, 0, 220), Size = UDim2.fromOffset(520, 160), AnchorPoint = Vector2.new(0.5, 0),
	BackgroundTransparency = 1, ZIndex = 40,
})
make("UIListLayout", toastList, {
	Padding = UDim.new(0, 6), HorizontalAlignment = Enum.HorizontalAlignment.Center, SortOrder = Enum.SortOrder.LayoutOrder,
})
local toastOrder = 0
local toasts: { Frame } = {}
local function toast(message: string, color: Color3)
	toastOrder += 1
	local t = make("Frame", toastList, {
		Size = UDim2.fromOffset(0, 40), AutomaticSize = Enum.AutomaticSize.X, BackgroundColor3 = INK,
		BorderSizePixel = 0, LayoutOrder = toastOrder,
	})
	corner(t, 14)
	outline(t, color, 3)
	pop(t)
	-- une fenêtre ouverte : un seul message, sur son bandeau
	toastList.Position = UDim2.new(0.5, 0, 0, if dim.Visible then 22 else 220)
	make("UIPadding", t, { PaddingLeft = UDim.new(0, 18), PaddingRight = UDim.new(0, 18) })
	make("TextLabel", t, {
		Size = UDim2.fromScale(0, 1), AutomaticSize = Enum.AutomaticSize.X, BackgroundTransparency = 1,
		Text = message, TextSize = 17, Font = BODY, TextColor3 = WHITE,
	})
	table.insert(toasts, t)
	while #toasts > (if dim.Visible then 1 else 3) do
		(table.remove(toasts, 1) :: Frame):Destroy()
	end
	task.delay(3, function()
		local i = table.find(toasts, t)
		if i then
			table.remove(toasts, i)
			t:Destroy()
		end
	end)
end

local function floater(message: string, color: Color3, size: number)
	local t = make("TextLabel", root, {
		Position = UDim2.fromScale(0.5, 0.6), Size = UDim2.fromOffset(500, 70), AnchorPoint = Vector2.new(0.5, 0.5),
		BackgroundTransparency = 1, Text = message, TextSize = size, Font = TITLE, TextColor3 = color,
		TextStrokeTransparency = 0.2, TextStrokeColor3 = INK, ZIndex = 30,
	})
	tween(t, 1.3, { Position = UDim2.fromScale(0.5, 0.46), TextTransparency = 1, TextStrokeTransparency = 1 })
	task.delay(1.4, function()
		t:Destroy()
	end)
end

-- Étincelles sur la machine qui vient d'être améliorée
local function spark(position: Vector3, color: Color3)
	local p = make("Part", workspace, {
		Name = "Etincelles", Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, Transparency = 1,
		Size = Vector3.new(6, 1, 5), CFrame = CFrame.new(position),
	})
	local emitter = make("ParticleEmitter", p, {
		Texture = "rbxasset://textures/particles/sparkles_main.dds", Enabled = false, Color = ColorSequence.new(color),
		Speed = NumberRange.new(8, 16), Lifetime = NumberRange.new(0.6, 1.2), SpreadAngle = Vector2.new(40, 40),
		LightEmission = 0.8, Size = NumberSequence.new(0.9), Acceleration = Vector3.new(0, -14, 0),
	})
	emitter:Emit(45)
	task.delay(2, function()
		p:Destroy()
	end)
end

-- Petit panneau au retour du joueur
local function welcome(info: { offline: number, gift: number, streak: number })
	local box = frame(root, UDim2.fromScale(0.5, 0.5), UDim2.fromOffset(440, 236), Vector2.new(0.5, 0.5), PANEL, 22)
	box.ZIndex = 45
	outline(box, GOLD, 4)
	label(box, 0, 14, 440, 40, "Bon retour !", 34, GOLD, TITLE, Enum.TextXAlignment.Center)
	local y = 66
	if info.offline > 0 then
		label(box, 0, y, 440, 26, `🌙 Pendant ton absence : {Config.money(info.offline)}`, 18, WHITE, BODY, Enum.TextXAlignment.Center)
		y += 36
	end
	if info.gift > 0 then
		label(box, 0, y, 440, 26, `🎁 Cadeau du jour {info.streak} : {Config.money(info.gift)}`, 18, WHITE, BODY, Enum.TextXAlignment.Center)
	end
	local ok = make("TextButton", box, {
		Position = UDim2.new(0.5, 0, 1, -18), Size = UDim2.fromOffset(200, 56), AnchorPoint = Vector2.new(0.5, 1),
		BackgroundColor3 = GREEN, BorderSizePixel = 0, Text = "Super !", TextSize = 24, Font = TITLE, TextColor3 = INK,
	})
	corner(ok, 16)
	ok.Activated:Connect(function()
		play(ping, 1.3)
		box:Destroy()
	end)
end

-- Nouveau billet débloqué ----------------------------------------------------
local beamColor: Color3? = nil
local reveal: Frame? = nil
local function celebrate(title: string, tier: number, subtitle: string)
	if reveal then
		reveal:Destroy()
	end
	toggleShop(false)
	closeMap()
	local info = Config.Tiers[tier]
	local r = make("Frame", root, { Size = UDim2.fromScale(1, 1), BackgroundColor3 = INK, BackgroundTransparency = 0.35, BorderSizePixel = 0, ZIndex = 50 })
	reveal = r
	local box = make("Frame", r, {
		Position = UDim2.fromScale(0.5, 0.5), Size = UDim2.fromOffset(620, 420), AnchorPoint = Vector2.new(0.5, 0.5), BackgroundTransparency = 1,
	})
	local scale = make("UIScale", box, { Scale = 0.3 })
	label(box, 0, 0, 620, 54, title, 46, GOLD, TITLE, Enum.TextXAlignment.Center)
	local holder = make("Frame", box, { Position = UDim2.fromOffset(70, 74), Size = UDim2.fromOffset(480, 218), BackgroundTransparency = 1 })
	local bill = BillArt.draw(holder, tier, 218)
	revealHolos = BillArt.holograms(bill)
	task.delay(1.5, function() -- petit passage sous la lumière bleue
		if bill.Parent then
			BillArt.setUV(bill, true)
		end
	end)
	outline(holder, info.color, 6)
	label(box, 0, 310, 620, 44, info.name, 36, WHITE, TITLE, Enum.TextXAlignment.Center)
	label(box, 0, 356, 620, 26, subtitle, 18, MUTED, BODY, Enum.TextXAlignment.Center)
	tween(scale, 0.45, { Scale = 1 }, Enum.EasingStyle.Back)
	for i = 1, 4 do
		task.delay(i * 0.11, play, ping, 0.8 + i * 0.2)
	end
	task.delay(3.4, function()
		if reveal == r then
			reveal = nil
			revealHolos = {}
		end
		r:Destroy()
	end)
end

-- Flèche au sol vers l'objectif -----------------------------------------------
local targetPart = make("Part", workspace, {
	Name = "Objectif", Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, Transparency = 1, Size = Vector3.new(1, 1, 1),
})
local targetPoint = make("Attachment", targetPart, {})
local beam = make("Beam", targetPart, {
	Attachment1 = targetPoint, Width0 = 1.2, Width1 = 1.2, FaceCamera = true, LightEmission = 0.6, Segments = 1,
	Color = ColorSequence.new(GOLD), Transparency = NumberSequence.new(0.25), Enabled = false,
})
-- Prochain point à rejoindre en passant par les rues (voir le plan dans Config)
local cityStep: (Vector3, Vector3) -> Vector3
local function outside(p: Vector3): boolean
	return math.abs(p.X) > Config.City.X or math.abs(p.Z) > Config.City.Z
end
local function nextStep(from: Vector3, to: Vector3): Vector3
	if outside(from) then
		-- traverser la rivière par le pont
		local river = Config.RIVER_X
		if (from.X < river) ~= (to.X < river) and math.abs(from.X - river) > 34 then
			return Vector3.new(river + (if from.X < river then -30 else 30), 2, 0)
		elseif not outside(to) and math.abs(from.X) > Config.City.X then
			return Vector3.new(math.sign(from.X) * (Config.City.X - 12), 2, 0)
		end
		return to
	elseif outside(to) then
		if math.abs(to.X) <= Config.City.X and math.sign(from.Z) == math.sign(to.Z) and math.abs(from.Z) > 78 then
			return to -- tout droit entre les jardins
		end
		return cityStep(from, Vector3.new((if math.abs(to.X) > Config.City.X then math.sign(to.X) else (if from.X < 0 then -1 else 1)) * (Config.City.X + 14), 2, 0))
	end
	return cityStep(from, to)
end
cityStep = function(from: Vector3, to: Vector3): Vector3
	local function zone(z: number): number?
		if math.abs(z) < 52 then
			return 0
		elseif math.abs(z) > 78 then
			return math.sign(z)
		end
		return nil -- dans une rue transversale
	end
	local here, goal = zone(from.Z), zone(to.Z)
	if here == goal then
		return to
	end
	local street = Config.streetBetween(from.X, if here then to.X else from.X)
	if not here then
		local s = math.sign(from.Z)
		return Vector3.new(street, 2, if goal == s then s * 90 else s * 30)
	end
	local s = if here == 0 then goal :: number else here
	local near, far = s * 30, s * 90
	if here ~= 0 then
		near, far = far, near
	end
	return Vector3.new(street, 2, if math.abs(from.X - street) > 6 then near else far)
end

-- Météo et course, affichées par chaque joueur
local extras = {} :: { [string]: any }
do
	local Lighting = game:GetService("Lighting")
	local sky = make("Part", workspace, {
		Name = "Ciel", Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, CastShadow = false, Transparency = 1, Size = Vector3.new(90, 1, 90),
	})
	local function emitter(props: { [string]: any }): ParticleEmitter
		props.Texture = "rbxasset://textures/particles/sparkles_main.dds"
		props.EmissionDirection = Enum.NormalId.Bottom
		props.Enabled = false
		return make("ParticleEmitter", sky, props)
	end
	local rain = emitter({
		Rate = 420, Lifetime = NumberRange.new(0.7), Speed = NumberRange.new(75, 90), Size = NumberSequence.new(0.5), Squash = NumberSequence.new(3),
		Orientation = Enum.ParticleOrientation.VelocityParallel, Color = ColorSequence.new(rgb(190, 214, 240)), Transparency = NumberSequence.new(0.45), LightEmission = 0.1,
	})
	local snow = emitter({
		Rate = 160, Lifetime = NumberRange.new(5), Speed = NumberRange.new(7, 11), Size = NumberSequence.new(0.35), SpreadAngle = Vector2.new(25, 25),
		Color = ColorSequence.new(rgb(255, 255, 255)), Transparency = NumberSequence.new(0.1), LightEmission = 0.4,
	})
	local grey = make("ColorCorrectionEffect", Lighting, { Name = "Pluie", TintColor = rgb(255, 255, 255) })
	local wet: boolean? = nil
	extras.wet = false
	-- dix fois par seconde ; sheltered : le joueur est sous son toit
	function extras.update(sheltered: boolean, light: boolean)
		extras.light = light
		local eye = camera.CFrame.Position
		local now = Config.raining(workspace:GetServerTimeNow())
		if now ~= wet then
			wet = now
			extras.wet = now
			tween(grey, 4, { TintColor = if now then rgb(206, 216, 232) else rgb(255, 255, 255), Saturation = if now then -0.18 else 0 })
			local terrain = workspace:FindFirstChildOfClass("Terrain")
			local clouds = terrain and terrain:FindFirstChildOfClass("Clouds")
			if clouds then
				tween(clouds, 6, { Cover = if now then 0.92 else 0.55, Color = if now then rgb(168, 176, 190) else rgb(255, 250, 244) })
			end
		end
		local high = eye.Y > 70 or math.max(math.abs(eye.X) / 700, math.abs(eye.Z) / 660) > 0.86 -- près des sommets, il neige
		rain.Enabled = now and not high and not sheltered
		snow.Enabled = high and not sheltered
		rain.Rate, snow.Rate = if light then 140 else 420, if light then 60 else 160
	end
	function extras.raceText()
		local race = state and (state :: any).race
		if race then
			local time = workspace:GetServerTimeNow() - race.at
			goalText.Text = `🏁 {string.format("%d:%02d", time // 60, time % 60)}   Porte {race.gate - 1}/{Config.RACE_GATES}`
		end
	end
	function extras.follow()
		if rain.Enabled or snow.Enabled then
			sky.CFrame = CFrame.new(camera.CFrame.Position + camera.CFrame.LookVector * 22 + Vector3.new(0, 34, 0))
		end
	end

	-- porte de la prochaine étape
	local portal = make("Model", nil, { Name = "Porte" })
	local pieces = {}
	for i, piece in ipairs({ { -13, 7, 1.4, 14 }, { 13, 7, 1.4, 14 }, { 0, 14.6, 27.4, 1.4 } }) do
		pieces[i] = { offset = CFrame.new(piece[1], piece[2], 0), part = make("Part", portal, {
			Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, CastShadow = false, Material = Enum.Material.Neon, Color = GREEN, Size = Vector3.new(piece[3], piece[4], 1.4),
		}) }
	end
	local shown = 0
	function extras.gate(): Vector3?
		local s = state :: any
		local race = s and s.race
		local folder = race and workspace:FindFirstChild("Carte") and workspace.Carte:FindFirstChild("Course")
		local spot = folder and folder:FindFirstChild("Etape" .. ((race.gate - 1) % Config.RACE_GATES + 1))
		if not spot then
			shown = 0
			portal.Parent = nil
			return nil
		end
		if shown ~= race.gate then
			shown = race.gate
			for _, piece in ipairs(pieces) do
				piece.part.CFrame = spot.CFrame * piece.offset
				piece.part.Color = if race.gate > Config.RACE_GATES then GOLD else GREEN
			end
			portal.Parent = workspace
		end
		return spot.CFrame.Position + Vector3.new(0, 2, 0)
	end
end

local goalPosition: Vector3? = nil
local goalColor = GOLD
local function pointTo(position: Vector3?, color: Color3)
	goalPosition, goalColor = position, color
end
local function updateArrow()
	local position, color = goalPosition, goalColor
	local character = player.Character
	local hrp = character and character:FindFirstChild("HumanoidRootPart")
	local attachment = hrp and hrp:FindFirstChild("RootAttachment")
	if not attachment and hrp then
		attachment = hrp:FindFirstChild("Fleche") or make("Attachment", hrp, { Name = "Fleche" })
	end
	-- un repère posé sur la carte passe avant l'objectif, sauf pendant une descente
	if worldMap.marker and hrp and not (state and (state :: any).raid) then
		if ((hrp.CFrame.Position - worldMap.marker) * Vector3.new(1, 0, 1)).Magnitude < 14 then
			worldMap.marker = nil
			play(ping, 1.6)
		else
			position, color = worldMap.marker + Vector3.new(0, 2, 0), WHITE
		end
	end
	local gate = extras.gate()
	if gate then
		position, color = gate, GREEN
	end
	if position and attachment then
		targetPart.CFrame = CFrame.new(if gate then gate else nextStep(hrp.CFrame.Position, position))
		beam.Attachment0 = attachment
		if color ~= beamColor then
			beamColor = color
			beam.Color = ColorSequence.new(color)
		end
		beam.Enabled = true
	else
		beam.Enabled = false
	end
end

local shownCash = -1
local shownTier = 0
local giftReady = false
local carryingPrinter = false

-- Mode placement : la machine flotte devant le joueur, par pas de 1 stud ----------
local placing: string? = nil
local turn = 0
local refused = false -- le joueur a annulé : on n'insiste pas tant qu'il reste dans la base
local ghost = make("Part", workspace, {
	Name = "Fantome", Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, CastShadow = false,
	Material = Enum.Material.ForceField, Transparency = 1, Size = Vector3.new(8, 4, 7),
})
local placeBar = frame(root, UDim2.new(0.5, 0, 1, -86), UDim2.fromOffset(470, 60), Vector2.new(0.5, 1), PANEL, 18)
placeBar.Visible = false
local placeSpot: { number }? = nil
local placeOk = false

local function stopPlacing()
	placing = nil
	placeBar.Visible = false
	ghost.Transparency = 1
	ghost.CFrame = CFrame.new(0, -300, 0)
	ProximityPromptService.Enabled = true
end
local function startPlacing(id: string)
	placing = id
	turn = 0
	placeBar.Visible = true
	ghost.Transparency = 0
	ghost.Size = if id == "nouvelle" or Config.isPrinter(id) then Vector3.new(5, 3.4, 4) else Vector3.new(8, 5, 7)
	ProximityPromptService.Enabled = false
end
local function confirmPlace()
	if placing and placeSpot and placeOk then
		remotes.Place:FireServer(placing, placeSpot[1], placeSpot[2], placeSpot[3])
		play(ping, 1.2)
		stopPlacing()
	else
		play(ping, 0.5)
	end
end
local function rotatePlace()
	turn = (turn + 90) % 360
	play(click, 1.2)
end
local function cancelPlace()
	refused = true
	stopPlacing()
end
for i, b in ipairs({
	{ "Poser (E)", GREEN, confirmPlace }, { "Tourner (R)", GOLD, rotatePlace }, { "Annuler (X)", RED, cancelPlace },
} :: { any }) do
	local button = make("TextButton", placeBar, {
		Position = UDim2.fromOffset(10 + (i - 1) * 152, 9), Size = UDim2.fromOffset(146, 42), BackgroundColor3 = b[2], BorderSizePixel = 0,
		Text = b[1], TextSize = 18, Font = TITLE, TextColor3 = INK,
	})
	corner(button, 12)
	chunky(button)
	button.Activated:Connect(b[3])
end
UserInputService.InputBegan:Connect(function(input, processed)
	if processed or not placing then
		return
	end
	if input.KeyCode == Enum.KeyCode.E then
		confirmPlace()
	elseif input.KeyCode == Enum.KeyCode.R then
		rotatePlace()
	elseif input.KeyCode == Enum.KeyCode.X then
		cancelPlace()
	end
end)
local function updatePlacing(s: State, home: CFrame)
	local character = player.Character
	local hrp = character and character:FindFirstChild("HumanoidRootPart")
	if not hrp then
		return
	end
	local here = home:PointToObjectSpace(hrp.CFrame.Position)
	local isInside = Config.inBase(here, s.levels.base)
	if not isInside then
		refused = false
		if placing then
			stopPlacing()
		end
		return
	end
	if not placing then
		if carryingPrinter and not refused then
			startPlacing("nouvelle")
		end
		return
	end
	if placing == "nouvelle" and not carryingPrinter then
		stopPlacing()
		return
	end
	local front = home:PointToObjectSpace((hrp.CFrame * CFrame.new(0, 0, -7)).Position)
	local spot = { math.round(front.X), math.round(front.Z), turn }
	placeSpot = spot
	local id = if placing == "nouvelle" then "imp" .. (s.levels.imprimantes + 1) else placing :: string
	placeOk = Config.canPlace(id, spot, s.levels.base, s.layout, s.levels.imprimantes)
	ghost.Color = if placeOk then GREEN else RED
	ghost.CFrame = home * CFrame.new(spot[1], ghost.Size.Y / 2 + 0.2, spot[2]) * CFrame.Angles(0, math.rad(turn), 0)
end
local uvOn = false
local cardHolos: { UIGradient } = {}
local revealHolos: { UIGradient } = {}

local function toggleUV()
	uvOn = not uvOn
	uvButton.BackgroundColor3 = if uvOn then rgb(150, 90, 255) else rgb(70, 80, 235)
	local bill = billHolder:FindFirstChild("Bill")
	if bill then
		BillArt.setUV(bill, uvOn)
	end
	play(click, if uvOn then 1.5 else 1)
end
uvButton.Activated:Connect(toggleUV)
UserInputService.InputBegan:Connect(function(input, processed)
	if not processed and input.KeyCode == Enum.KeyCode.G then
		toggleUV()
	end
end)
local warnedSave = false

local function plotFrame(index: number): CFrame
	local model = plotsFolder:FindFirstChild("Entrepot" .. index)
	return if model then (model:GetAttribute("CF") or CFrame.new()) else CFrame.new()
end

local function buyerPosition(index: number): Vector3
	return (Config.facing(Config.BuyerSpots[index]) * CFrame.new(0, 2, -5)).Position
end

local function render(s: State)
	local realism = Config.realism(s.levels)
	local tier = Config.tier(realism)
	local info = Config.Tiers[tier]
	local value = Config.billValue(s.levels, s.rebirths)
	local capacity = Config.capacity(s.levels)
	local best = Config.bestBuyer(realism, s.tired)

	if tier ~= shownTier then
		shownTier = tier
		local bill = BillArt.draw(billHolder, tier, 106)
		BillArt.setUV(bill, uvOn)
		cardHolos = BillArt.holograms(bill)
		cardStroke.Color = info.color
	end
	tierText.Text = info.name
	local upcoming = Config.Tiers[tier + 1]
	realismText.Text = if upcoming then `Réalisme {realism} % / {upcoming.at} %` else "Réalisme 100 %"
	tween(realismFill, 0.3, { Size = UDim2.fromScale(realism / 100, 1) })
	realismFill.BackgroundColor3 = info.color
	valueText.Text = `{Config.money(value)} par billet` .. (if s.rebirths > 0 then ` (x{s.rebirths + 1})` else "")
	local auto = Config.deliveryRate(s.levels) * value
	rateText.Text = if auto > 0 then `🛵 {Config.money(auto)}/s` else `Caisse {s.stock}/{capacity}`

	for i, row in ipairs(missionRows) do
		local m = s.missions[i]
		local info2 = Config.Missions[m.kind]
		row.text.Text = `{info2.icon} {string.format(info2.text, Config.format(m.goal))}`
		row.reward.Text = "+" .. Config.money(Config.missionReward(m, s.levels, s.rebirths))
		tween(row.fill, 0.3, { Size = UDim2.fromScale(math.clamp(m.done / m.goal, 0, 1), 1) })
	end

	-- le meilleur prix possible, heure de pointe comprise
	local bestMult = Config.Buyers[best].mult * (1 - s.tired[best] * Config.TIRED)
	local rush = s.rush
	if rush and realism >= Config.Buyers[rush].min and Config.Buyers[rush].mult * Config.RUSH_MULT > bestMult then
		best = rush
		bestMult = Config.Buyers[rush].mult * Config.RUSH_MULT
	end
	local units = s.bag + s.gold * (Config.GOLD_VALUE - 1)
	bagText.Text = `🎒 {s.bag}/{capacity}` .. (if s.gold > 0 then `  ⭐{s.gold}` else "")
	bagValue.Text = if s.bag > 0 then `vaut {Config.money(units * value * bestMult * (1 + s.fame * Config.FAME_BONUS))}` else ""
	tween(bagFill, 0.2, { Size = UDim2.fromScale(math.clamp(s.bag / capacity, 0, 1), 1) })

	local heat = math.floor(s.heat)
	local stars = string.rep("★", s.wanted)
	heatText.Text = `{if s.night then "🌙 " else ""}{if extras.wet then "🌧️ " else ""}Suspicion {heat} %{if s.wanted > 0 then "  " .. stars else ""}`
	tween(heatFill, 0.3, { Size = UDim2.fromScale(s.heat / 100, 1) })
	heatFill.BackgroundColor3 = if heat >= 70 then RED elseif heat >= 40 then rgb(240, 160, 60) else rgb(46, 132, 88)

	local affordable = 0
	trophyReady = 0
	for _, row in ipairs(rows) do
		if row.update(s) then
			affordable += 1
		end
	end
	tabCount("succes", trophyReady)
	local points = Config.talentPoints(s.levels, s.rebirths)
	tabCount("talents", points)
	rideOwned = s.levels.trottinette > 0
	rideCaption.Text = if s.riding then "DESCENDRE" elseif rideOwned then "ROULER" else Config.money(Config.cost("trottinette", 0, s.rebirths))
	rideIcon.Text = Config.Rides[math.max(1, s.levels.trottinette)].icon
	rideCaption.TextSize = if s.riding then 12 else 15
	tabCount("materiel", affordable)

	renderPhone(s.offers, s.deal)
	sheetText.Text = Config.format(s.sheets)
	inkText.Text = Config.format(s.ink)
	local low = capacity / 2
	sheetText.TextColor3 = if s.sheets < low then RED else WHITE
	inkText.TextColor3 = if s.ink < low then RED else WHITE
	local parcels, carried = 0, nil
	for _, o in ipairs(s.orders) do
		if o.carried then
			carried = o.id
		elseif o.ready then
			parcels += 1
		end
	end
	truckText.Text = `🚚 {#s.orders} colis`
	truckBox.Visible = #s.orders > 0
	dock.Size = UDim2.fromOffset(if #s.orders > 0 then 616 else 508, 60)
	local strike = s.levels.greve > 0
	for i, info2 in ipairs({
		{ "🎖️ Rang", Config.rank(s.rebirths) },
		{ "⚡ Production", string.format("%.1f billets/s", 1 / Config.interval(s.levels)) },
		{ "👷 Employés", if strike then "En grève !" else tostring(Config.workers(s.levels)) },
		{ "🧬 Points de talent", tostring(Config.talentPoints(s.levels, s.rebirths)) },
		{ "🚓 Recherche", if s.wanted > 0 then string.rep("★", s.wanted) else "Aucune" },
		{ "🌙 Hors ligne", `{Config.money(Config.offlineRate(s.levels, s.rebirths) * 3600)}/h` },
	}) do
		infoTexts[i].name.Text = info2[1]
		infoTexts[i].value.Text = info2[2]
	end
	carryingPrinter = false
	for _, o in ipairs(s.orders) do
		carryingPrinter = carryingPrinter or (o.id == "imprimantes" and o.carried)
	end
	raidLayer.Visible = s.raid ~= nil
	fixerButton.Visible = s.broken and not s.raid
	local home = plotFrame(s.plot)
	local computer = (home * CFrame.new(Config.Computer[1], 2, Config.Computer[2] - 3)).Position
	if s.raid then
		raidTitle.Text = `POLICE ! {math.ceil(s.raid)} s`
		goalText.Text = "Rentre dans ta base pour éviter l'amende"
		pointTo((home * CFrame.new(0, 2, -20)).Position, RED)
	elseif s.race then
		extras.raceText()
	elseif s.bag == 0 and s.tutorial < 2 then
		goalText.Text = "1. Ramasse tes billets dans la caisse"
		pointTo((home * CFrame.new(0, 2, -11)).Position, GOLD)
	elseif s.tutorial < 2 then
		goalText.Text = "2. Va vendre ton sac à Kévin, au bac à sable"
		pointTo(buyerPosition(1), GOLD)
	elseif s.tutorial < 3 then
		goalText.Text = `3. Commande du matériel sur l'ordinateur ({Config.money(Config.cost("papier", 0, s.rebirths))})`
		pointTo(computer, GOLD)
	elseif carried then
		if carried == "imprimantes" then
			goalText.Text = "🔧 Va dans ta base pour poser l'imprimante"
			pointTo((home * CFrame.new(9, 2, -14)).Position, GOLD)
		else
			local spot = if carried == "presse" then { 0, Config.pressZ(s.levels.presse) } else Config.spotOf(s.layout, carried, s.levels.base)
			goalText.Text = `🔧 Installe : {Config.LineById[carried].title}`
			pointTo((home * CFrame.new(spot[1], 2, spot[2])).Position, GOLD)
		end
	elseif s.broken then
		goalText.Text = if s.fixAt then "🚐 Le réparateur s'occupe de ta presse" else "⚠️ Presse en panne ! Appelle un réparateur"
		pointTo(nil, GOLD)
	elseif parcels > 0 then
		goalText.Text = "📦 Récupère ton colis devant ta base"
		pointTo((home * CFrame.new(14.5, 2, -29)).Position, GOLD)
	elseif (s.sheets == 0 or s.ink == 0) and not orderOf(s, if s.sheets == 0 then "feuilles" else "cartouches") then
		goalText.Text = if s.sheets == 0 then "📄 Plus de feuilles : commande-en (ordinateur)" else "🎨 Plus d'encre : commande-en (ordinateur)"
		pointTo(computer, GOLD)
	elseif s.deal then
		if s.bag >= s.deal.count then
			goalText.Text = `📱 Livre {s.deal.count} billets : {Config.DealSpots[s.deal.spot].name}`
			pointTo((Config.dealFrame(s.deal.spot) * CFrame.new(0, 2, -4)).Position, rgb(170, 120, 255))
		else
			goalText.Text = `📱 Remplis ton sac pour le contrat : {s.bag}/{s.deal.count}`
			pointTo((home * CFrame.new(0, 2, -11)).Position, GOLD)
		end
	else
		pointTo(nil, GOLD)
		-- tout le matériel permis par la base est acheté : il reste à payer le prochain lieu
		local saving = s.levels.base < #Config.Bases - 1
		for _, line in ipairs(Config.Lines) do
			saving = saving and s.levels[line.id] >= Config.Bases[s.levels.base + 1].limit
		end
		if heat >= 70 then
			goalText.Text = "Trop de suspicion ! Attends avant de revendre"
		elseif rush and best == rush and s.bag > 0 then
			goalText.Text = `🔥 {Config.Buyers[rush].name} paie double, vite !`
			pointTo(buyerPosition(rush), rgb(255, 140, 40))
		elseif Config.cost("base", s.levels.base, s.rebirths) and s.cash >= Config.cost("base", s.levels.base, s.rebirths) then
			goalText.Text = `Agrandis ta base : {baseNames[s.levels.base + 2]} !`
			pointTo((home * CFrame.new(-15, 2, -29)).Position, GOLD)
		elseif s.bag >= capacity then
			goalText.Text = `Sac plein, meilleur client : {Config.Buyers[best].name}`
		elseif realism >= 100 then
			goalText.Text = "Va à l'aéroport pour changer d'identité"
		elseif giftReady then
			goalText.Text = "🎁 Un cadeau t'attend sur l'ordinateur"
		elseif affordable > 0 then
			goalText.Text = `💻 {affordable} {if affordable > 1 then "achats possibles" else "achat possible"} sur l'ordinateur`
		elseif saving then
			local price = Config.cost("base", s.levels.base, s.rebirths) :: number
			goalText.Text = `🏗️ Économise pour : {baseNames[s.levels.base + 2]}  {Config.money(s.cash)} / {Config.money(price)}`
		elseif upcoming then
			goalText.Text = `Prochain billet : {upcoming.name}, à {upcoming.at} %`
		end
	end
end

remotes.State.OnClientEvent:Connect(function(new: State)
	local first = state == nil
	state = new
	if first then
		shownCash = new.cash
	end
	render(new)
	if not new.saving and not warnedSave then
		warnedSave = true
		toast("Sauvegarde indisponible : cette partie ne sera pas gardée", RED)
	end
end)

magasin = (require(Shared:WaitForChild("Magasin")) :: any).new({
	make = make, frame = frame, label = label, outline = outline, corner = corner, chunky = chunky, juicy = juicy, pop = pop, tween = tween, toast = toast,
	root = root, buy = remotes.Buy, player = player, input = UserInputService, TITLE = TITLE, BODY = BODY,
	colors = { INK = INK, PANEL = PANEL, SOFT = SOFT, WHITE = WHITE, MUTED = MUTED, GOLD = GOLD, GREEN = GREEN, RED = RED },
	click = function(speed: number)
		play(click, speed)
	end,
	ping = function(speed: number)
		play(ping, speed)
	end,
	state = function()
		return state
	end,
	fast = function()
		return extras.light == true
	end,
	closeOthers = function()
		togglePhone(false)
		toggleShop(false)
		closeMap()
	end,
})

remotes.Notice.OnClientEvent:Connect(function(kind: string, message: string, extra: any)
	if magasin.notice(kind, message, extra) then
		return
	end
	if kind == "sell" then
		floater(message, GREEN, 54)
		play(ping, 1.4)
	elseif kind == "pickup" then
		floater(message, WHITE, 30)
		play(click, 1.3)
	elseif kind == "buy" then
		toast(message, GREEN)
		play(ping, 1)
	elseif kind == "tier" then
		celebrate("NOUVEAU BILLET !", extra, "Tes billets valent plus cher")
	elseif kind == "rebirth" then
		celebrate("NOUVELLE IDENTITÉ !", 1, message)
	elseif kind == "spark" then
		local s = state
		local model = s and plotsFolder:FindFirstChild("Entrepot" .. s.plot)
		local station = model and model:FindFirstChild(message)
		local base = station and station:FindFirstChild("Base")
		if base then
			spark(base.CFrame.Position + Vector3.new(0, 3, 0), Config.LineById[message].color)
		end
	elseif kind == "base" then
		toggleShop(false)
		closeMap()
		floater(message, GOLD, 64)
		toast(`Matériel débloqué jusqu'au niveau {extra}`, GREEN)
		for i = 1, 4 do
			task.delay(i * 0.11, play, ping, 0.7 + i * 0.2)
		end
		local s = state
		if s then
			spark((plotFrame(s.plot) * CFrame.new(0, 6, -20)).Position, GOLD)
		end
	elseif kind == "gold" then
		floater("⭐ " .. message .. " ⭐", GOLD, 46)
		play(ping, 1.8)
	elseif kind == "mission" then
		toast("🎯 " .. message, GOLD)
		play(ping, 1.5)
	elseif kind == "rush" then
		toast(message, rgb(255, 140, 40))
		play(ping, 1.1)
	elseif kind == "welcome" then
		welcome(extra)
	elseif kind == "broken" then
		toast(message, RED)
		play(ping, 0.6)
	elseif kind == "trophy" then
		toast(message, GOLD)
		play(ping, 1.5)
	elseif kind == "move" then
		startPlacing(message)
	elseif kind == "parcel" then
		toast(message, GOLD)
		play(ping, 1.25)
	elseif kind == "phone" then
		toast(message, rgb(170, 120, 255))
		task.spawn(play, ping, 1.7)
		task.delay(0.15, play, ping, 2)
	elseif kind == "deal" then
		toast("📱 " .. message, GREEN)
		play(ping, 1.3)
	elseif kind == "raid" then
		togglePhone(false)
		toggleShop(false)
		closeMap()
	elseif kind == "escaped" then
		toast(message, GREEN)
		play(ping, 1.6)
	else -- error, caught
		toast(message, RED)
		play(ping, 0.5)
	end
end)

-- Adapter la taille de l'interface à l'écran --------------------------------------
local function fit()
	local view = gui.AbsoluteSize
	if view.X < 1 then
		view = camera.ViewportSize
	end
	local scale = math.clamp(math.min(view.X / 1180, view.Y / 640), 0.5, 1.4)
	rootScale.Scale = scale
	root.Size = UDim2.fromScale(1 / scale, 1 / scale)
	local w, h = view.X / scale, view.Y / scale
	phone.Position = if w > 700 then UDim2.new(1, -14, 0.5, 0) else UDim2.new(0.5, 165, 0.5, 0)
	local width = math.min(860, w - 24)
	shop.Size = UDim2.fromOffset(width, math.min(616, h - 24))
	-- autant de cartes par ligne que la place le permet
	local inner = width - 200
	local columns = math.max(1, inner // 212)
	grid.CellSize = UDim2.fromOffset(inner // columns - 8, 168)
	sideScale.Scale = math.min(1, inner / 676)
end
gui:GetPropertyChangedSignal("AbsoluteSize"):Connect(fit)

-- Seul le propriétaire voit les boutons d'action de son entrepôt -------------------
local function watchPrompt(model: Instance, prompt: ProximityPrompt)
	local function check()
		if prompt.Enabled and model:GetAttribute("Owner") ~= player.UserId then
			prompt.Enabled = false
		end
	end
	prompt:GetPropertyChangedSignal("Enabled"):Connect(check)
	check()
end

-- Billets sur les convoyeurs ----------------------------------------------------
local POOL = 6
local VIEW_DISTANCE = 130
local fast = false -- graphismes allégés
type Belt = { model: Instance, cf: CFrame, tier: number, screenTier: number, bills: { any }, travel: number, shown: boolean, holos: { UIGradient } }
local belts: { Belt } = {}

-- Police et réparateur : le serveur donne un but dix fois par seconde, on y glisse à chaque image
local function addMover(m: Instance)
	if m:IsA("Model") and (m.Name == "Police" or m.Name == "Reparateur") then
		table.insert(movers, m)
	end
end

local function addPlot(model: Instance)
	local pc = model:FindFirstChild("Ordinateur", true)
	if pc then
		(pc :: ProximityPrompt).Triggered:Connect(function()
			toggleShop()
		end)
	end
	for _, d in ipairs(model:GetDescendants()) do
		if d:IsA("ProximityPrompt") then
			watchPrompt(model, d)
		end
	end
	model.DescendantAdded:Connect(function(d)
		if d:IsA("ProximityPrompt") then
			watchPrompt(model, d)
		end
	end)
	model.ChildAdded:Connect(addMover)
	table.insert(belts, {
		model = model, cf = model:GetAttribute("CF") or CFrame.new(), tier = 0, screenTier = 0, bills = {}, travel = 0, shown = false, holos = {},
	})
end

local function makeBills(belt: Belt)
	for i = 1, POOL do
		local p = make("Part", workspace, {
			Name = "Billet", Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, CastShadow = false,
			Size = Vector3.new(3.3, 0.06, 1.5), Color = rgb(240, 236, 220),
		})
		local g = make("SurfaceGui", p, {
			Face = Enum.NormalId.Top, ZIndexBehavior = Enum.ZIndexBehavior.Sibling, SizingMode = Enum.SurfaceGuiSizingMode.FixedSize, CanvasSize = Vector2.new(440, 200), MaxDistance = 90,
		})
		belt.bills[i] = { part = p, gui = g }
	end
end

-- Les modèles mobiles sont soudés à leur pièce principale : une seule pièce à bouger
local function place(m: Model, cf: CFrame)
	local root = m.PrimaryPart
	if root then
		root.CFrame = cf
	end
end

-- Employés et imprimantes en mouvement. La position de départ est notée sur le modèle lui-même.
local function restOf(m: Model): CFrame
	local rest = m:GetAttribute("Repos")
	if not rest then
		rest = if m.PrimaryPart then m.PrimaryPart.CFrame else m:GetPivot()
		m:SetAttribute("Repos", rest)
	end
	return rest
end
local function animate(belt: Belt, time: number)
	local running = belt.model:GetAttribute("Running")
	local team = belt.model:FindFirstChild("Equipe")
	local printers = belt.model:FindFirstChild("Imprimantes")
	for i, m in ipairs(team and team:GetChildren() or {}) do
		if m:IsA("Model") then
			local rest = restOf(m)
			if team and team:GetAttribute("Greve") then
				place(m, rest)
			elseif m.Name == "Imprimeur" then
				local beat = if running then math.sin(time * 6 + i) else 0
				place(m, rest * CFrame.Angles(-0.07 - beat * 0.07, 0, 0))
			else -- surveille à gauche et à droite
				place(m, rest * CFrame.Angles(0, math.sin(time * 0.8 + i) * 0.7, 0))
			end
		end
	end
	for i, m in ipairs(printers and printers:GetChildren() or {}) do
		if m:IsA("Model") then
			local rest = restOf(m)
			place(m, if running then rest * CFrame.new(math.sin(time * 31 + i) * 0.04, 0, 0) else rest)
		end
	end
end

local function updateBelt(belt: Belt, dt: number)
	-- la base des autres joueurs s'anime de plus près seulement
	local mine = belt.model:GetAttribute("Owner") == player.UserId
	local near = (camera.CFrame.Position - belt.cf.Position).Magnitude < (if mine then VIEW_DISTANCE elseif fast then 45 else 85)
	local tier = belt.model:GetAttribute("Tier") or 1
	if near and #belt.bills == 0 then
		makeBills(belt)
	end
	if near and tier ~= belt.tier then
		belt.tier = tier
		belt.holos = {}
		for _, bill in ipairs(belt.bills) do
			bill.art = BillArt.draw(bill.gui, tier, 200)
			bill.uv = false
			for _, g in ipairs(BillArt.holograms(bill.art)) do
				table.insert(belt.holos, g)
			end
		end
		local screen = belt.model:FindFirstChild("Screen")
		local screenGui = screen and screen:FindFirstChild("BillGui")
		if screenGui then
			for _, g in ipairs(BillArt.holograms(BillArt.draw(screenGui, tier, 228))) do
				table.insert(belt.holos, g)
			end
		end
	end
	local owned = belt.model:GetAttribute("Owner") ~= 0
	local show = near and owned
	if show and belt.model:GetAttribute("Running") then
		belt.travel = (belt.travel + dt / (belt.model:GetAttribute("Interval") or 1) / POOL) % 1
	end
	local small = belt.model:GetAttribute("Petite")
	if show or belt.shown then
		for i, bill in ipairs(belt.bills) do
			local t = (belt.travel + i / POOL) % 1
			local z = 10.5 - t * 19
			local uv = z < 0.4 and z > -4.4
			local place = CFrame.new(0, 2.86, z) * CFrame.Angles(0, (i % 3 - 1) * 0.08, 0)
			if small then
				-- sort de la petite imprimante et tombe dans la caisse
				local p = t * 3
				uv = false
				place = if p < 1 then CFrame.new(0, 2.95 - math.max(0, p - 0.4) ^ 2 * 5, -5 - p * 5.5) * CFrame.Angles(-math.max(0, p - 0.4) * 0.8, 0, 0) else CFrame.new(0, -400, 0)
			end
			bill.part.CFrame = if show then belt.cf * place else CFrame.new(0, -400, 0)
			-- sous le portique bleu (z de 0 à -4), le billet révèle ses marques cachées
			if uv ~= bill.uv and bill.art then
				bill.uv = uv
				BillArt.setUV(bill.art, uv)
			end
		end
	end
	if show then
		animate(belt, os.clock())
	end
	belt.shown = show
end

-- Voitures et passants : un simple aller sans fin sur un trajet de 540 studs
local alive = workspace:WaitForChild("Carte"):WaitForChild("Vivant")
type Walker = { model: Model, route: string, way: number, side: number, start: number, speed: number, hidden: boolean, extra: boolean }
local walkers: { Walker } = {}
local function addWalker(m: Instance)
	table.insert(walkers, {
		model = m :: Model, route = m:GetAttribute("Route"), way = m:GetAttribute("Sens"), side = m:GetAttribute("Cote") or 1,
		start = m:GetAttribute("Depart"), speed = m:GetAttribute("Vitesse"), hidden = false, extra = #walkers % 2 == 1,
	} :: any)
end
for _, m in ipairs(alive:GetChildren()) do
	addWalker(m)
end
alive.ChildAdded:Connect(addWalker)

local ring = Config.roadPath(1, 6)
local function laneZ(w: Walker, x: number): number
	-- contourne la fontaine par le rond-point
	local turn = if math.abs(x) < 19 then math.sqrt(361 - x * x) else 0
	return w.way * math.max(6, turn)
end
-- Où il est, et un point juste devant lui
local function walkerAt(w: Walker, time: number): (Vector3, Vector3)
	local d = w.start + time * w.speed
	if w.route == "boucle" then
		local n = #ring - 1
		local function on(at: number): Vector3
			local k = math.floor(at) % n
			return ring[k + 1]:Lerp(ring[k + 2], at % 1)
		end
		local at = (d / 6 * w.way) % n
		local here, ahead = on(at), on(at + w.way * 0.8)
		local side = (ahead - here).Unit:Cross(Vector3.yAxis) * 4
		return here + side, ahead + side
	elseif w.route == "avenue" then -- du vieux village à la sortie est
		local x = (d % 1000 - 500) * w.way - 90
		return Vector3.new(x, 0, laneZ(w, x)), Vector3.new(x + w.way, 0, laneZ(w, x + w.way))
	end
	-- les passants font demi-tour au bout du trottoir
	local lap = d % 1040
	local way = if lap < 520 then 1 else -1
	local x = if lap < 520 then lap - 260 else 780 - lap
	return Vector3.new(x, 0, w.side * 24), Vector3.new(x + way, 0, w.side * 24)
end

local function updateWalker(w: Walker, time: number)
	local here, ahead = walkerAt(w, time)
	if (fast and w.extra) or (camera.CFrame.Position - here).Magnitude > (if fast then 130 else 260) then
		if not w.hidden then
			w.hidden = true
			place(w.model, CFrame.new(0, -300, 0))
		end
		return
	end
	w.hidden = false
	local walking = w.route == "trottoir"
	local y = if walking then 4.6 + math.abs(math.sin(time * 7 + w.start)) * 0.25 else 1.75
	local base = Vector3.new(here.X, y, here.Z)
	place(w.model, CFrame.lookAt(base, Vector3.new(ahead.X, y, ahead.Z)))
end

local function updateMovers(dt: number)
	for i = #movers, 1, -1 do
		local m = movers[i]
		local goal, root = m:GetAttribute("But"), m.PrimaryPart
		if not m.Parent then
			table.remove(movers, i)
		elseif goal and root then
			local far = (root.CFrame.Position - goal.Position).Magnitude > 30
			root.CFrame = if far then goal else root.CFrame:Lerp(goal, 1 - math.exp(-dt * 12))
		end
	end
end
workspace.ChildAdded:Connect(addMover)
for _, m in ipairs(workspace:GetChildren()) do
	addMover(m)
end

-- Graphismes : complets, ou allégés pour les appareils lents
local Lighting = game:GetService("Lighting")
local map = workspace:WaitForChild("Carte")
local details = map:WaitForChild("Details")
local chosen = false -- le joueur a choisi lui-même
local function setFast(on: boolean)
	fast = on
	Lighting.GlobalShadows = not on
	for _, e in ipairs(Lighting:GetChildren()) do
		if e:IsA("PostEffect") and not e:IsA("ColorCorrectionEffect") then
			e.Enabled = not on
		end
	end
	details.Parent = if on then nil else map
	graphicsButton.Text = if on then "⚡ Graphismes : rapides" else "✨ Graphismes : beaux"
end
setFast(false)
graphicsButton.Activated:Connect(function()
	chosen = true
	setFast(not fast)
	play(click, 1.1)
end)
-- Sous 28 images par seconde deux mesures de suite, on allège tout seul
local frames, measured, slow = 0, 0, 0
local function watchSpeed(dt: number)
	if chosen or fast or dt > 1 then
		return
	end
	frames += 1
	measured += dt
	if measured >= 6 then
		slow = if frames / measured < 28 then slow + 1 else 0
		frames, measured = 0, 0
		if slow >= 2 then
			setFast(true)
			toast("⚡ Graphismes allégés pour plus de fluidité", GOLD)
		end
	end
end

local coin = workspace:WaitForChild("Carte"):WaitForChild("Coin")
local coinFrame = coin.CFrame
local clock = 0
local sirenAt = 0

-- Fait glisser les couleurs des hologrammes
local function shimmer(gradients: { UIGradient })
	local offset = Vector2.new(math.sin(clock * 1.4) * 0.45, 0)
	for i, g in ipairs(gradients) do
		g.Offset = offset
		g.Rotation = 45 + math.sin(clock * 0.8 + i) * 40
	end
end
-- Toit effacé quand on est dedans et que la caméra passe au-dessus
local function updateRoof(belt: Belt)
	local level = belt.model:GetAttribute("Niveau")
	local shell = belt.model:FindFirstChild("Murs")
	local roof = shell and shell:FindFirstChild("Toit")
	local character = player.Character
	local hrp = character and character:FindFirstChild("HumanoidRootPart") :: BasePart?
	if not level or not roof or not hrp then
		return
	end
	local info = Config.Bases[level + 1]
	local here = belt.cf:PointToObjectSpace(hrp.CFrame.Position)
	local eye = belt.cf:PointToObjectSpace(camera.CFrame.Position)
	local inside = math.abs(here.X) < info.half + 1 and here.Z > -26 and here.Z < info.back + 1
	local value = if inside and eye.Y > info.height - 1 then 1 else 0
	if inside then
		extras.insideAt = os.clock()
	end
	for _, d in ipairs(roof:GetChildren()) do
		(d :: BasePart).LocalTransparencyModifier = value
	end
end

local textAt = 0
-- Position assise en moto et en voiture (animations fournies par Roblox)
local sitTrack: AnimationTrack? = nil
local ingotFolder = map:WaitForChild("Lingots")
local shownFound = -1
local function updateRide(s: any)
	local sit = s.riding and s.levels.trottinette >= 2
	if sit and not sitTrack then
		local humanoid = player.Character and player.Character:FindFirstChildOfClass("Humanoid")
		local animator = humanoid and humanoid:FindFirstChildOfClass("Animator")
		if animator then
			local animation = Instance.new("Animation")
			animation.AnimationId = if humanoid.RigType == Enum.HumanoidRigType.R15 then "rbxassetid://2506281703" else "rbxassetid://178130996"
			local track = animator:LoadAnimation(animation)
			track.Priority = Enum.AnimationPriority.Action
			track.Looped = true
			track:Play(0.1)
			sitTrack = track
		end
	elseif not sit and sitTrack then
		sitTrack:Stop(0.1)
		sitTrack = nil
	end
	if #s.found ~= shownFound then
		shownFound = #s.found
		for i = 1, #Config.Ingots do
			local bar = ingotFolder:FindFirstChild("Lingot" .. i)
			if bar and table.find(s.found, i) then
				bar.Transparency = 1
				bar.ParticleEmitter.Enabled = false
			end
		end
	end
end
player.CharacterAdded:Connect(function()
	sitTrack = nil
end)

local function updateTexts()
	worldMap.update()
	magasin.update()
	extras.raceText()
	extras.update(extras.insideAt ~= nil and os.clock() - extras.insideAt < 0.5, fast)
	-- le téléphone prend la droite de l'écran : le reste se décale
	local shift = if phone.Visible and phone.Position.X.Scale == 1 then -150 else 0
	if dock.Position.X.Offset ~= shift then
		dock.Position = UDim2.new(0.5, shift, 1, -12)
		goalBox.Position = UDim2.new(0.5, shift, 0, 102)
	end
	for _, belt in ipairs(belts) do
		updateRoof(belt)
	end
	local s = state
	if s then
		updateRide(s)
		if #s.orders == 0 then
			truckTime.Text = "rien en route"
		else
			local soon = math.huge
			for _, o in ipairs(s.orders) do
				if not o.ready then
					soon = math.min(soon, o.ends)
				end
			end
			truckTime.Text = if soon < math.huge then "⏱ " .. clockText(soon) else "arrivé !"
		end
		if s.broken then
			fixerButton.Text = if s.fixAt then `🚐 Réparé dans {clockText(s.fixAt)}` else `📞 Appeler un réparateur (Q) : {Config.money(Config.fixerPrice(s.levels, s.rebirths))}`
		end
		local giftLeft = if s.giftAt then s.giftAt - workspace:GetServerTimeNow() else nil
		giftReady = giftLeft ~= nil and giftLeft <= 0
		giftButton.Text = if not giftLeft then "🎁 Plus de cadeau aujourd'hui" elseif giftReady then "🎁 Prendre mon cadeau !" else `🎁 Prochain cadeau dans {clockText(s.giftAt :: number)}`
		if shop.Visible and (s.raid or not atComputer()) then
			toggleShop(false)
		end
	end
	if phone.Visible then
		for _, card in ipairs(offerCards) do
			if card.frame.Visible then
				card.time.Text = "⏱ " .. clockText(card.ends)
			end
		end
	end
end
RunService.RenderStepped:Connect(function(dt: number)
	clock += dt
	watchSpeed(dt)
	-- textes : dix fois par seconde suffisent
	if clock >= textAt then
		textAt = clock + 0.1
		updateTexts()
	end
	local s = state
	if s then
		updatePlacing(s, plotFrame(s.plot))
		local gap = s.cash - shownCash
		if gap ~= 0 then
			shownCash = if math.abs(gap) < 1 then s.cash else shownCash + gap * math.min(1, dt * 9)
			cashText.Text = Config.money(shownCash + 0.5)
			purseText.Text = cashText.Text
		end
		if s.raid then
			local blue = math.floor(clock * 4) % 2 == 0
			for _, edge in ipairs(raidEdges) do
				edge.BackgroundColor3 = if blue then rgb(60, 110, 255) else RED
			end
			if clock > sirenAt then
				sirenAt = clock + 0.35
				play(ping, if blue then 0.7 else 0.95)
			end
		end
	end
	extras.follow()
	magasin.step()
	coin.CFrame = CFrame.Angles(0, clock * 0.8, 0) * coinFrame
	updateArrow()
	local time = workspace:GetServerTimeNow() % 100000
	for _, w in ipairs(walkers) do
		updateWalker(w, time)
	end
	updateMovers(dt)
	if shop.Visible then
		shimmer(cardHolos)
	end
	shimmer(revealHolos)
	for _, belt in ipairs(belts) do
		updateBelt(belt, dt)
		if belt.shown and not fast then
			shimmer(belt.holos)
		end
	end
end)

plotsFolder.ChildAdded:Connect(addPlot)
for _, model in ipairs(plotsFolder:GetChildren()) do
	addPlot(model)
end
gui.Parent = player:WaitForChild("PlayerGui")
fit()
remotes.Ready:FireServer()
