--!strict
-- Magasins et fontaine, côté joueur : panneau d'achat, contrôle du billet, foule et effets.
-- ui : les outils d'interface de Main.client. Le serveur décide de tout.
local Config = require(script.Parent:WaitForChild("Config")) :: any

local Magasin = {}

function Magasin.new(ui: any)
	local make, frame, label, outline, corner = ui.make, ui.frame, ui.label, ui.outline, ui.corner
	local c = ui.colors
	local root: Frame, buy: RemoteEvent, player: Player = ui.root, ui.buy, ui.player
	local center = Enum.TextXAlignment.Center
	local api = {}

	-- Panneau d'achat -----------------------------------------------------------
	local panel = frame(root, UDim2.fromScale(0.5, 0.5), UDim2.fromOffset(640, 430), Vector2.new(0.5, 0.5), c.PANEL, 26)
	panel.Name = "Magasin"
	panel.Visible = false
	panel.Active = true
	panel.ZIndex = 22
	outline(panel, c.INK, 5)
	local title = label(panel, 22, 10, 520, 40, "", 26, c.GOLD, ui.TITLE)
	local close = make("TextButton", panel, {
		Position = UDim2.new(1, -12, 0, 10), Size = UDim2.fromOffset(42, 40), AnchorPoint = Vector2.new(1, 0),
		BackgroundColor3 = c.RED, BorderSizePixel = 0, Text = "X", TextSize = 21, Font = ui.TITLE, TextColor3 = c.WHITE,
	})
	corner(close, 12)
	ui.juicy(close)
	local checkBox = frame(panel, UDim2.fromOffset(18, 58), UDim2.fromOffset(604, 62), Vector2.zero, c.INK, 16)
	local checkIcon = label(checkBox, 10, 0, 50, 62, "", 34, c.WHITE, ui.BODY, center)
	local checkText = label(checkBox, 68, 8, 370, 24, "", 17, c.WHITE, ui.TITLE)
	local checkHint = label(checkBox, 68, 33, 380, 20, "", 13, c.MUTED, ui.BODY)
	local riskText = label(checkBox, 440, 0, 150, 62, "", 19, c.GREEN, ui.TITLE, Enum.TextXAlignment.Right)
	local cards = {}
	local opened = 0
	for i = 1, 3 do
		local card = frame(panel, UDim2.fromOffset(18 + (i - 1) * 205, 134), UDim2.fromOffset(194, 238), Vector2.zero, c.INK, 18)
		outline(card, c.SOFT, 2)
		local plate = frame(card, UDim2.fromOffset(57, 14), UDim2.fromOffset(80, 80), Vector2.zero, c.SOFT, 24)
		local button = make("TextButton", card, {
			Position = UDim2.new(0, 10, 1, -10), Size = UDim2.new(1, -20, 0, 42), AnchorPoint = Vector2.new(0, 1), Name = "Payer" .. i,
			BackgroundColor3 = c.GREEN, BorderSizePixel = 0, Text = "", TextSize = 17, Font = ui.TITLE, TextColor3 = c.INK,
		})
		corner(button, 13)
		ui.chunky(button)
		ui.juicy(button)
		local info = label(card, 8, 124, 178, 54, "", 13, c.MUTED, ui.BODY, center)
		info.TextWrapped = true
		cards[i] = { plate = plate, icon = label(plate, 0, 0, 80, 80, "", 46, c.WHITE, ui.BODY, center), name = label(card, 4, 100, 186, 24, "", 18, c.WHITE, ui.TITLE, center), info = info, button = button }
		button.Activated:Connect(function()
			local shop = Config.Shops[opened]
			if shop then
				ui.click(1)
				buy:FireServer("achat:" .. shop.items[i].id)
			end
		end)
	end
	label(panel, 18, 384, 604, 34, "Le vendeur contrôle ton billet. Appuie sur DISTRAIRE quand le curseur est dans le vert !", 14, c.MUTED, ui.BODY, center)

	local function nearShop(): boolean
		local shop = Config.Shops[opened]
		local hrp = player.Character and player.Character:FindFirstChild("HumanoidRootPart") :: BasePart?
		return shop ~= nil and hrp ~= nil and (hrp.CFrame.Position - shop.pos).Magnitude < Config.SHOP_RANGE
	end
	function api.close()
		panel.Visible = false
	end
	close.Activated:Connect(function()
		ui.click(0.9)
		api.close()
	end)

	local function refresh()
		local s = ui.state()
		local shop = Config.Shops[opened]
		if not panel.Visible or not s or not shop then
			return
		end
		if s.raid or not nearShop() then
			api.close()
			return
		end
		local check = Config.Checks[Config.checkOf(opened, workspace:GetServerTimeNow())]
		local risk = Config.checkRisk(check, Config.realism(s.levels))
		title.Text = `{shop.icon} {shop.name}`
		checkIcon.Text = check.icon
		checkText.Text = `{shop.clerk} : {check.name}`
		checkHint.Text = `Tranquille à partir de {check.need} % de réalisme. Il change de méthode souvent`
		riskText.Text = `Risque {math.floor(risk * 100 + 0.5)} %`
		riskText.TextColor3 = if risk > 0.5 then c.RED elseif risk > 0.2 then c.GOLD else c.GREEN
		for i, item in ipairs(shop.items) do
			local card = cards[i]
			local price = Config.shopPrice(item, s.levels)
			card.plate.BackgroundColor3 = shop.color
			card.icon.Text, card.name.Text, card.info.Text = item.icon, item.name, item.text
			local worn = s.clothes[item.id]
			local can = s.bag >= price
			card.button.Text = if worn then (if worn == 2 then "Enlever" else "Mettre") else `{price} faux billets`
			card.button.BackgroundColor3 = if worn then c.GOLD elseif can then c.GREEN else c.SOFT
			card.button.TextColor3 = if worn or can then c.INK else c.MUTED
		end
	end

	-- Contrôle du billet : un curseur va et vient, il faut distraire le vendeur dans le vert ----------
	local exam = frame(root, UDim2.new(0.5, 0, 0.5, 60), UDim2.fromOffset(520, 178), Vector2.new(0.5, 0.5), c.INK, 24)
	exam.Name = "Controle"
	exam.Visible = false
	exam.Active = true
	exam.ZIndex = 45
	local examStroke = outline(exam, c.GOLD, 4)
	local examText = label(exam, 10, 10, 500, 28, "", 19, c.WHITE, ui.TITLE, center)
	local track = frame(exam, UDim2.fromOffset(20, 50), UDim2.fromOffset(480, 40), Vector2.zero, c.PANEL, 14)
	local zone = frame(track, UDim2.fromScale(0.5, 0), UDim2.fromScale(0.2, 1), Vector2.new(0.5, 0), c.GREEN, 10)
	local cursor = frame(track, UDim2.fromScale(0, 0.5), UDim2.fromOffset(8, 52), Vector2.new(0.5, 0.5), c.WHITE, 4)
	outline(cursor, c.INK, 2)
	local distract = make("TextButton", exam, {
		Name = "Distraire", Position = UDim2.fromOffset(120, 106), Size = UDim2.fromOffset(280, 56), BackgroundColor3 = c.GOLD, BorderSizePixel = 0,
		Text = "DISTRAIRE", TextSize = 24, Font = ui.TITLE, TextColor3 = c.INK,
	})
	corner(distract, 18)
	ui.chunky(distract)
	ui.juicy(distract)
	local current: any = nil
	local function press()
		if current and not current.pressed and workspace:GetServerTimeNow() - current.at < Config.CHECK_TIME then
			local at = Config.cursorAt(workspace:GetServerTimeNow() - current.at)
			local good = math.abs(at - current.zone) <= current.width / 2
			current.pressed, current.stop = true, at
			distract.Text = if good then "« Oh, un pigeon ! »" else "Raté... il se méfie"
			distract.BackgroundColor3 = if good then c.GREEN else c.RED
			examStroke.Color = distract.BackgroundColor3
			ui.ping(if good then 1.7 else 0.5)
			buy:FireServer("distraire:" .. string.format("%.3f", at))
		end
	end
	distract.Activated:Connect(press)
	ui.input.InputBegan:Connect(function(input: InputObject, processed: boolean)
		if not processed and input.KeyCode == Enum.KeyCode.R then
			press()
		end
	end)

	-- Fontaine : attroupement, foule et pluie de billets ------------------------------------------
	local crowdBox = frame(root, UDim2.new(0.5, 0, 0, 144), UDim2.fromOffset(420, 40), Vector2.new(0.5, 0), c.INK, 20)
	crowdBox.Name = "Attroupement"
	crowdBox.Visible = false
	outline(crowdBox, c.INK, 3)
	local crowdFill = frame(crowdBox, UDim2.fromOffset(0, 0), UDim2.fromScale(0, 1), Vector2.zero, c.GREEN, 20)
	local crowdText = label(crowdBox, 0, 0, 420, 40, "", 16, c.WHITE, ui.TITLE, center)
	crowdText.ZIndex = 5
	local buffText = label(root, 14, 0, 420, 28, "", 17, c.WHITE, ui.TITLE)
	buffText.Position = UDim2.new(0, 16, 1, -44)
	buffText.TextStrokeTransparency = 0.2
	buffText.TextStrokeColor3 = c.INK

	local fans: { Model } = {}
	local fansOut = false
	local function animateFans(crowd: number)
		if crowd <= 0 then
			if fansOut then
				fansOut = false
				for _, fan in ipairs(fans) do
					fan.Parent = nil
				end
			end
			return
		end
		if #fans == 0 then -- des passants de la ville, copiés à la première distribution
			for _, m in ipairs(workspace.Carte.Vivant:GetChildren()) do
				if m.Name == "Passant" then
					table.insert(fans, m:Clone())
				end
			end
		end
		fansOut = true
		local time = workspace:GetServerTimeNow()
		local count = math.ceil(crowd / 100 * #fans)
		for i, fan in ipairs(fans) do
			if i <= count then
				local a = i / #fans * math.pi * 2 + 0.3
				local spot = Vector3.new(math.cos(a) * 16.5, 4.7 + math.abs(math.sin(time * 5 + i * 1.7)) * 1.6, math.sin(a) * 16.5)
				;(fan.PrimaryPart :: BasePart).CFrame = CFrame.lookAt(spot, Vector3.new(0, spot.Y, 0))
				if not fan.Parent then
					fan.Parent = workspace
				end
			else
				fan.Parent = nil
			end
		end
	end

	local function billRain(from: Vector3)
		for i = 1, if ui.fast() then 6 else 14 do
			local a = i * 2.4
			local p = make("Part", workspace, {
				Name = "BilletLance", Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, CastShadow = false,
				Size = Vector3.new(1.5, 0.05, 0.7), Color = Color3.fromRGB(150, 206, 130), CFrame = CFrame.new(from) * CFrame.Angles(a, a * 2, 0),
			})
			local reach = 5 + i % 5 * 2
			local top = from + Vector3.new(math.cos(a) * reach * 0.6, 8 + i % 4 * 2, math.sin(a) * reach * 0.6)
			ui.tween(p, 0.5, { CFrame = CFrame.new(top) * CFrame.Angles(a * 3, a, 2) })
			task.delay(0.5, function()
				ui.tween(p, 1.6, { CFrame = CFrame.new(from.X + math.cos(a) * reach, 0.6, from.Z + math.sin(a) * reach) * CFrame.Angles(0, a * 4, 0), Transparency = 0.2 })
			end)
			task.delay(2.4, function()
				p:Destroy()
			end)
		end
	end
	local function fireworks(from: Vector3)
		for burst = 0, 2 do
			task.delay(burst * 0.6, function()
				local top = from + Vector3.new(burst * 9 - 9, 34 + burst * 5, 0)
				local color = Color3.fromHSV((burst * 0.33 + 0.05) % 1, 0.8, 1)
				for i = 1, if ui.fast() then 10 else 24 do
					local dir = Vector3.new(math.cos(i * 2.4) * math.sin(i), math.cos(i), math.sin(i * 2.4) * math.sin(i))
					local p = make("Part", workspace, {
						Name = "Etincelle", Anchored = true, CanCollide = false, CanQuery = false, CanTouch = false, CastShadow = false,
						Material = Enum.Material.Neon, Shape = Enum.PartType.Ball, Size = Vector3.new(1, 1, 1), Color = color, CFrame = CFrame.new(top),
					})
					ui.tween(p, 1.3, { CFrame = CFrame.new(top + dir * 15 - Vector3.new(0, 4, 0)), Transparency = 1 })
					task.delay(1.4, function()
						p:Destroy()
					end)
				end
				ui.ping(0.6 + burst * 0.3)
			end)
		end
	end

	-- renvoie vrai si le message était pour ce module
	function api.notice(kind: string, message: string, extra: any): boolean
		if kind == "magasin" then
			opened = extra
			ui.closeOthers()
			panel.Visible = true
			ui.pop(panel)
			refresh()
		elseif kind == "controle" then
			current = extra
			api.close()
			examText.Text = message
			zone.Position = UDim2.fromScale(extra.zone, 0)
			zone.Size = UDim2.fromScale(extra.width, 1)
			distract.Text = "DISTRAIRE"
			distract.BackgroundColor3 = c.GOLD
			examStroke.Color = c.GOLD
			exam.Visible = true
			ui.pop(exam)
		elseif kind == "verdict" then
			current = nil
			exam.Visible = false
			ui.toast(message, if extra then c.GREEN else c.RED)
			ui.ping(if extra then 1.5 else 0.5)
		elseif kind == "billets" then
			billRain(extra)
		elseif kind == "artifice" then
			fireworks(extra)
		else
			return false
		end
		return true
	end

	-- à chaque image
	function api.step()
		if current then
			local at = current.stop or Config.cursorAt(workspace:GetServerTimeNow() - current.at)
			cursor.Position = UDim2.fromScale(at, 0.5)
			if workspace:GetServerTimeNow() - current.at > Config.CHECK_TIME + 3 then -- réponse perdue
				current = nil
				exam.Visible = false
			end
		end
		local s = ui.state()
		if s then
			animateFans(s.crowd)
		end
	end
	-- dix fois par seconde
	function api.update()
		refresh()
		local s = ui.state()
		if not s then
			return
		end
		crowdBox.Position = UDim2.new(0.5, 0, 0, if s.broken then 200 else 144) -- sous le bouton du réparateur
		crowdBox.Visible = s.crowd > 0 and not s.raid
		crowdText.Text = if s.crowd > 60 then `👥 {s.crowd} % · PARS, la police arrive !` else `👥 Attroupement {s.crowd} % · ne traîne pas`
		crowdFill.Size = UDim2.fromScale(math.clamp(s.crowd / 100, 0, 1), 1)
		crowdFill.BackgroundColor3 = if s.crowd > 60 then c.RED elseif s.crowd > 30 then Color3.fromRGB(214, 140, 40) else Color3.fromRGB(46, 132, 88)
		local parts = {}
		if s.fame > 0 then
			table.insert(parts, `❤️ {s.fame} %`)
		end
		for _, shop in ipairs(Config.Shops) do
			for _, item in ipairs(shop.items) do
				local left = (s.buffs[item.id] or 0) - workspace:GetServerTimeNow()
				if left > 0 then
					table.insert(parts, `{item.icon} {string.format("%d:%02d", left // 60, left % 60)}`)
				end
			end
		end
		buffText.Text = table.concat(parts, "   ")
	end
	return api
end

return Magasin
