--!strict
-- Interface, effets et billets animés. N'envoie que des demandes : le serveur décide.
local Players = game:GetService("Players")
local ReplicatedStorage = game:GetService("ReplicatedStorage")
local RunService = game:GetService("RunService")
local TweenService = game:GetService("TweenService")
local UserInputService = game:GetService("UserInputService")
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
local INK, PANEL, SOFT = rgb(24, 26, 38), rgb(36, 39, 56), rgb(56, 60, 84)
local WHITE, MUTED = rgb(248, 248, 252), rgb(178, 182, 204)
local GOLD, GREEN, RED = rgb(255, 204, 72), rgb(88, 206, 120), rgb(240, 82, 82)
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
local function play(s: Sound, speed: number)
	s.PlaybackSpeed = speed
	s:Play()
end

-- Écran --------------------------------------------------------------------
local gui = make("ScreenGui", nil, { Name = "Jeu", ResetOnSpawn = false, ZIndexBehavior = Enum.ZIndexBehavior.Sibling })
local root = make("Frame", gui, { Name = "Root", Size = UDim2.fromScale(1, 1), BackgroundTransparency = 1 })
local rootScale = make("UIScale", root, {})

-- Argent et suspicion (haut, centre)
local cashPill = frame(root, UDim2.new(0.5, 0, 0, 8), UDim2.fromOffset(280, 54), Vector2.new(0.5, 0), PANEL, 18)
outline(cashPill, GOLD, 3)
local cashText = label(cashPill, 10, 2, 260, 50, "0 $", 36, GOLD, TITLE, Enum.TextXAlignment.Center)

local heatBox = frame(root, UDim2.new(0.5, 0, 0, 70), UDim2.fromOffset(280, 26), Vector2.new(0.5, 0), PANEL, 13)
local _, heatFill = bar(heatBox, 4, 4, 272, 18, GREEN)
local heatText = label(heatBox, 0, 0, 280, 26, "Suspicion 0 %", 14, WHITE, BODY, Enum.TextXAlignment.Center)
heatText.ZIndex = 5

-- Carte du billet (gauche)
local card = frame(root, UDim2.new(0, 14, 0.42, 0), UDim2.fromOffset(264, 252), Vector2.new(0, 0.5), PANEL, 18)
local cardStroke = outline(card, SOFT, 3)
local billHolder = frame(card, UDim2.fromOffset(12, 12), UDim2.fromOffset(240, 110), Vector2.zero, INK, 8)
local tierText = label(card, 14, 128, 236, 26, "", 21, WHITE, TITLE)
local realismText = label(card, 14, 156, 236, 18, "", 14, MUTED, BODY)
local _, realismFill = bar(card, 14, 178, 236, 14, GOLD)
local valueText = label(card, 14, 200, 236, 20, "", 16, GREEN, BODY)
local rateText = label(card, 14, 222, 236, 18, "", 13, MUTED, BODY)

-- Sac (bas, centre)
local bagBox = frame(root, UDim2.new(0.5, 0, 1, -14), UDim2.fromOffset(340, 58), Vector2.new(0.5, 1), PANEL, 16)
local bagText = label(bagBox, 14, 6, 312, 24, "", 18, WHITE, TITLE)
local bagValue = label(bagBox, 14, 6, 312, 24, "", 16, GREEN, BODY, Enum.TextXAlignment.Right)
local _, bagFill = bar(bagBox, 14, 35, 312, 14, GOLD)

local goalBox = frame(root, UDim2.new(0.5, 0, 1, -80), UDim2.fromOffset(460, 34), Vector2.new(0.5, 1), INK, 17)
goalBox.BackgroundTransparency = 0.2
local goalText = label(goalBox, 12, 0, 436, 34, "", 16, WHITE, BODY, Enum.TextXAlignment.Center)

-- Bouton boutique (droite)
local shopButton = make("TextButton", root, {
	Position = UDim2.new(1, -14, 0.42, 0), Size = UDim2.fromOffset(104, 104), AnchorPoint = Vector2.new(1, 0.5),
	BackgroundColor3 = GREEN, BorderSizePixel = 0, Text = "", AutoButtonColor = true,
})
corner(shopButton, 22)
outline(shopButton, INK, 3)
label(shopButton, 0, 8, 104, 52, "🛒", 44, WHITE, BODY, Enum.TextXAlignment.Center)
label(shopButton, 0, 62, 104, 30, "ATELIER", 20, INK, TITLE, Enum.TextXAlignment.Center)
local badge = frame(shopButton, UDim2.new(1, -4, 0, 4), UDim2.fromOffset(34, 34), Vector2.new(0.5, 0.5), RED, 17)
local badgeText = label(badge, 0, 0, 34, 34, "", 19, WHITE, TITLE, Enum.TextXAlignment.Center)
badge.Visible = false

-- Atelier (boutique) -------------------------------------------------------
local shop = frame(root, UDim2.new(0.5, 0, 0, 70), UDim2.fromOffset(860, 570), Vector2.new(0.5, 0), PANEL, 22) -- sous l'argent, qui reste visible
shop.Visible = false
shop.Active = true
shop.ZIndex = 20
outline(shop, SOFT, 4)
label(shop, 24, 12, 300, 40, "Atelier", 34, WHITE, TITLE)
local shopHint = label(shop, 158, 22, 480, 24, "Du meilleur matériel = des billets plus réalistes", 15, MUTED, BODY)
local closeButton = make("TextButton", shop, {
	Position = UDim2.new(1, -14, 0, 12), Size = UDim2.fromOffset(44, 44), AnchorPoint = Vector2.new(1, 0),
	BackgroundColor3 = RED, BorderSizePixel = 0, Text = "X", TextSize = 24, Font = TITLE, TextColor3 = WHITE,
})
corner(closeButton, 14)
local list = make("ScrollingFrame", shop, {
	Position = UDim2.fromOffset(18, 66), Size = UDim2.new(1, -28, 1, -80), BackgroundTransparency = 1, BorderSizePixel = 0,
	ScrollBarThickness = 8, ScrollBarImageColor3 = MUTED, CanvasSize = UDim2.new(),
	AutomaticCanvasSize = Enum.AutomaticSize.Y, ScrollingDirection = Enum.ScrollingDirection.Y,
})
local grid = make("UIGridLayout", list, {
	CellSize = UDim2.fromOffset(402, 114), CellPadding = UDim2.fromOffset(10, 10), SortOrder = Enum.SortOrder.LayoutOrder,
})

type Row = { update: (number, number) -> () }
local rows: { [string]: Row } = {}
for order, line in ipairs(Config.Lines) do
	local row = make("Frame", list, { Name = line.id, LayoutOrder = order, BackgroundColor3 = INK, BorderSizePixel = 0 })
	corner(row, 14)
	local icon = frame(row, UDim2.fromOffset(10, 10), UDim2.fromOffset(62, 62), Vector2.zero, line.color, 14)
	label(icon, 0, 0, 62, 62, line.icon, 36, WHITE, BODY, Enum.TextXAlignment.Center)
	local name = label(row, 82, 8, 186, 24, "", 19, WHITE, TITLE)
	local now = label(row, 82, 33, 186, 18, "", 13, MUTED, BODY)
	local nextUp = label(row, 82, 53, 186, 18, "", 13, GREEN, BODY)
	local pips = {}
	for i = 1, Config.MAX_LEVEL do
		pips[i] = frame(row, UDim2.fromOffset(10 + (i - 1) * 52, 88), UDim2.fromOffset(46, 12), Vector2.zero, SOFT, 6)
	end
	local button = make("TextButton", row, {
		Position = UDim2.new(1, -10, 0.5, 0), Size = UDim2.fromOffset(112, 74), AnchorPoint = Vector2.new(1, 0.5),
		BackgroundColor3 = GREEN, BorderSizePixel = 0, Text = "", TextSize = 19, Font = TITLE, TextColor3 = INK,
	})
	corner(button, 14)
	button.Activated:Connect(function()
		play(click, 1)
		remotes.Buy:FireServer(line.id)
	end)
	rows[line.id] = {
		update = function(level: number, cash: number)
			local cost = Config.cost(line.id, level)
			name.Text = line.names[level + 1]
			if name.Text == "Aucun" or name.Text == "Personne" then
				name.Text = line.title
			end
			now.Text = Config.effect(line.id, level)
			nextUp.Text = if cost then `> {Config.effect(line.id, level + 1)}` else ""
			for i, pip in ipairs(pips) do
				pip.BackgroundColor3 = if i <= level then line.color else SOFT
			end
			button.Active = cost ~= nil
			button.AutoButtonColor = cost ~= nil
			if not cost then
				button.Text = "MAX"
				button.BackgroundColor3 = GOLD
				button.TextColor3 = INK
			else
				local can = cash >= cost
				button.Text = `Acheter\n{Config.money(cost)}`
				button.BackgroundColor3 = if can then GREEN else SOFT
				button.TextColor3 = if can then INK else MUTED
			end
		end,
	}
end

local function toggleShop(open: boolean?)
	local show = if open == nil then not shop.Visible else open
	if show == shop.Visible then
		return
	end
	shop.Visible = show
	play(click, if show then 1.2 else 0.9)
end
shopButton.Activated:Connect(function()
	toggleShop()
end)
closeButton.Activated:Connect(function()
	toggleShop(false)
end)
UserInputService.InputBegan:Connect(function(input, processed)
	if not processed and input.KeyCode == Enum.KeyCode.F then
		toggleShop()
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
local raidBox = frame(raidLayer, UDim2.new(0.5, 0, 0, 108), UDim2.fromOffset(440, 66), Vector2.new(0.5, 0), RED, 18)
local raidTitle = label(raidBox, 0, 4, 440, 34, "", 28, WHITE, TITLE, Enum.TextXAlignment.Center)
label(raidBox, 0, 38, 440, 20, "Cours jusqu'à ton entrepôt, suis la flèche", 15, WHITE, BODY, Enum.TextXAlignment.Center)

-- Messages -----------------------------------------------------------------
local toastList = make("Frame", root, {
	Position = UDim2.new(0.5, 0, 0, 182), Size = UDim2.fromOffset(520, 160), AnchorPoint = Vector2.new(0.5, 0),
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
	outline(t, color, 2)
	make("UIPadding", t, { PaddingLeft = UDim.new(0, 18), PaddingRight = UDim.new(0, 18) })
	make("TextLabel", t, {
		Size = UDim2.fromScale(0, 1), AutomaticSize = Enum.AutomaticSize.X, BackgroundTransparency = 1,
		Text = message, TextSize = 17, Font = BODY, TextColor3 = WHITE,
	})
	table.insert(toasts, t)
	if #toasts > 3 then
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

-- Nouveau billet débloqué ----------------------------------------------------
local reveal: Frame? = nil
local function celebrate(title: string, tier: number, subtitle: string)
	if reveal then
		reveal:Destroy()
	end
	toggleShop(false)
	local info = Config.Tiers[tier]
	local r = make("Frame", root, { Size = UDim2.fromScale(1, 1), BackgroundColor3 = INK, BackgroundTransparency = 0.35, BorderSizePixel = 0, ZIndex = 50 })
	reveal = r
	local box = make("Frame", r, {
		Position = UDim2.fromScale(0.5, 0.5), Size = UDim2.fromOffset(620, 420), AnchorPoint = Vector2.new(0.5, 0.5), BackgroundTransparency = 1,
	})
	local scale = make("UIScale", box, { Scale = 0.3 })
	label(box, 0, 0, 620, 54, title, 46, GOLD, TITLE, Enum.TextXAlignment.Center)
	local holder = make("Frame", box, { Position = UDim2.fromOffset(70, 74), Size = UDim2.fromOffset(480, 218), BackgroundTransparency = 1 })
	BillArt.draw(holder, tier, 218)
	outline(holder, info.color, 6)
	label(box, 0, 310, 620, 44, info.name, 36, WHITE, TITLE, Enum.TextXAlignment.Center)
	label(box, 0, 356, 620, 26, subtitle, 18, MUTED, BODY, Enum.TextXAlignment.Center)
	tween(scale, 0.45, { Scale = 1 }, Enum.EasingStyle.Back)
	for i = 1, 4 do
		task.delay(i * 0.11, play, ping, 0.8 + i * 0.2)
	end
	task.delay(3, function()
		if reveal == r then
			reveal = nil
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
local function pointTo(position: Vector3?, color: Color3)
	local character = player.Character
	local hrp = character and character:FindFirstChild("HumanoidRootPart")
	local attachment = hrp and hrp:FindFirstChild("RootAttachment")
	if not attachment and hrp then
		attachment = hrp:FindFirstChild("Fleche") or make("Attachment", hrp, { Name = "Fleche" })
	end
	if position and attachment then
		targetPart.CFrame = CFrame.new(position)
		beam.Attachment0 = attachment
		beam.Color = ColorSequence.new(color)
		beam.Enabled = true
	else
		beam.Enabled = false
	end
end

-- État reçu du serveur ---------------------------------------------------------
type State = {
	cash: number, stock: number, bag: number, heat: number, rebirths: number, levels: { [string]: number },
	raid: number?, saving: boolean, plot: number, tutorial: number,
}
local state: State? = nil
local shownCash = 0
local shownTier = 0
local warnedSave = false

local function plotFrame(index: number): CFrame
	local model = plotsFolder:FindFirstChild("Entrepot" .. index)
	return if model then (model:GetAttribute("CF") or CFrame.new()) else CFrame.new()
end

local function buyerPosition(index: number): Vector3
	local a = (index - 0.5) * math.pi * 2 / 6
	return Vector3.new(math.sin(a) * 60, 2, math.cos(a) * 60)
end

local function bestBuyer(realism: number): number
	local best = 1
	for i, buyer in ipairs(Config.Buyers) do
		if realism >= buyer.min then
			best = i
		end
	end
	return best
end

local function render(s: State)
	local realism = Config.realism(s.levels)
	local tier = Config.tier(realism)
	local info = Config.Tiers[tier]
	local value = Config.billValue(s.levels, s.rebirths)
	local capacity = Config.capacity(s.levels)
	local best = bestBuyer(realism)

	if tier ~= shownTier then
		shownTier = tier
		BillArt.draw(billHolder, tier, 106)
		cardStroke.Color = info.color
	end
	tierText.Text = info.name
	local upcoming = Config.Tiers[tier + 1]
	realismText.Text = if upcoming then `Réalisme {realism} %  (suivant : {upcoming.at} %)` else "Réalisme 100 %"
	tween(realismFill, 0.3, { Size = UDim2.fromScale(realism / 100, 1) })
	realismFill.BackgroundColor3 = info.color
	valueText.Text = `{Config.money(value)} par billet` .. (if s.rebirths > 0 then `  (bonus x{s.rebirths + 1})` else "")
	local auto = Config.deliveryRate(s.levels) * value
	rateText.Text = if auto > 0 then `Livreur : {Config.money(auto)}/s` else `Caisse : {s.stock}/{capacity} billets`

	bagText.Text = `🎒 Sac {s.bag}/{capacity}`
	bagValue.Text = if s.bag > 0 then `vaut {Config.money(s.bag * value * Config.Buyers[best].mult)}` else ""
	tween(bagFill, 0.2, { Size = UDim2.fromScale(math.clamp(s.bag / capacity, 0, 1), 1) })

	local heat = math.floor(s.heat)
	heatText.Text = `Suspicion {heat} %`
	tween(heatFill, 0.3, { Size = UDim2.fromScale(s.heat / 100, 1) })
	heatFill.BackgroundColor3 = if heat >= 70 then RED elseif heat >= 40 then rgb(240, 160, 60) else rgb(70, 160, 100)

	local affordable = 0
	for _, line in ipairs(Config.Lines) do
		local level = s.levels[line.id]
		local cost = Config.cost(line.id, level)
		if cost and s.cash >= cost then
			affordable += 1
		end
		rows[line.id].update(level, s.cash)
	end
	badge.Visible = affordable > 0
	badgeText.Text = tostring(affordable)

	raidLayer.Visible = s.raid ~= nil
	local home = plotFrame(s.plot)
	if s.raid then
		raidTitle.Text = `POLICE ! {math.ceil(s.raid)} s`
		goalText.Text = "Rentre dans ton entrepôt pour éviter l'amende"
		pointTo((home * CFrame.new(0, 2, -20)).Position, RED)
	elseif s.bag == 0 and s.tutorial < 2 then
		goalText.Text = "1. Ramasse tes billets dans la caisse"
		pointTo((home * CFrame.new(0, 2, -11)).Position, GOLD)
	elseif s.tutorial < 2 then
		goalText.Text = "2. Va vendre ton sac à Kévin, au bac à sable"
		pointTo(buyerPosition(1), GOLD)
	elseif s.tutorial < 3 then
		goalText.Text = `3. Achète du matériel dans l'atelier ({Config.money(Config.cost("papier", 0))})`
		pointTo(nil, GOLD)
	else
		pointTo(nil, GOLD)
		if heat >= 70 then
			goalText.Text = "Trop de suspicion ! Attends avant de revendre"
		elseif s.bag >= capacity then
			goalText.Text = `Sac plein, meilleur client : {Config.Buyers[best].name}`
		elseif realism >= 100 then
			goalText.Text = "Va à l'aéroport pour changer d'identité"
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

remotes.Notice.OnClientEvent:Connect(function(kind: string, message: string, extra: any)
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
	elseif kind == "raid" then
		toggleShop(false)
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
	local width = math.min(860, w - 24)
	shop.Size = UDim2.fromOffset(width, math.min(566, h - 80))
	shopHint.Visible = width > 720
	local columns = if width >= 850 then 2 else 1
	grid.CellSize = if columns == 2 then UDim2.fromOffset(402, 114) else UDim2.new(1, -14, 0, 114)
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
type Belt = { model: Instance, cf: CFrame, tier: number, screenTier: number, bills: { any }, travel: number, shown: boolean }
local belts: { Belt } = {}

local function addPlot(model: Instance)
	for _, d in ipairs(model:GetDescendants()) do
		if d:IsA("ProximityPrompt") then
			watchPrompt(model, d)
		end
	end
	table.insert(belts, {
		model = model, cf = model:GetAttribute("CF") or CFrame.new(), tier = 0, screenTier = 0, bills = {}, travel = 0, shown = false,
	})
end

local function makeBills(belt: Belt)
	for i = 1, POOL do
		local p = make("Part", workspace, {
			Name = "Billet", Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, CastShadow = false,
			Size = Vector3.new(3.3, 0.06, 1.5), Color = rgb(240, 236, 220),
		})
		local g = make("SurfaceGui", p, {
			Face = Enum.NormalId.Top, SizingMode = Enum.SurfaceGuiSizingMode.FixedSize, CanvasSize = Vector2.new(440, 200), MaxDistance = 90,
		})
		belt.bills[i] = { part = p, gui = g }
	end
end

local function updateBelt(belt: Belt, dt: number)
	local near = (camera.CFrame.Position - belt.cf.Position).Magnitude < VIEW_DISTANCE
	local tier = belt.model:GetAttribute("Tier") or 1
	if near and #belt.bills == 0 then
		makeBills(belt)
	end
	if near and tier ~= belt.tier then
		belt.tier = tier
		for _, bill in ipairs(belt.bills) do
			BillArt.draw(bill.gui, tier, 200)
		end
		local screen = belt.model:FindFirstChild("Screen")
		local screenGui = screen and screen:FindFirstChild("BillGui")
		if screenGui then
			BillArt.draw(screenGui, tier, 228)
		end
	end
	local owned = belt.model:GetAttribute("Owner") ~= 0
	local show = near and owned
	if show and belt.model:GetAttribute("Running") then
		belt.travel = (belt.travel + dt / (belt.model:GetAttribute("Interval") or 1) / POOL) % 1
	end
	if show or belt.shown then
		for i, bill in ipairs(belt.bills) do
			local t = (belt.travel + i / POOL) % 1
			bill.part.CFrame = if show
				then belt.cf * CFrame.new(0, 2.86, 10.5 - t * 19) * CFrame.Angles(0, (i % 3 - 1) * 0.08, 0)
				else CFrame.new(0, -400, 0)
		end
	end
	belt.shown = show
end

local coin = workspace:WaitForChild("Carte"):WaitForChild("Coin")
local coinFrame = coin.CFrame
local clock = 0
local sirenAt = 0
RunService.RenderStepped:Connect(function(dt: number)
	clock += dt
	local s = state
	if s then
		local gap = s.cash - shownCash
		shownCash = if math.abs(gap) < 1 then s.cash else shownCash + gap * math.min(1, dt * 9)
		cashText.Text = Config.money(shownCash + 0.5)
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
	coin.CFrame = CFrame.Angles(0, clock * 0.8, 0) * coinFrame
	for _, belt in ipairs(belts) do
		updateBelt(belt, dt)
	end
end)

plotsFolder.ChildAdded:Connect(addPlot)
for _, model in ipairs(plotsFolder:GetChildren()) do
	addPlot(model)
end
gui.Parent = player:WaitForChild("PlayerGui")
fit()
remotes.Ready:FireServer()
