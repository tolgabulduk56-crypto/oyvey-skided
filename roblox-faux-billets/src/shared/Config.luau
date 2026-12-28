--!strict
-- Tout l'équilibrage du jeu est ici : prix, vitesses, clients, police.
local Config = {}

Config.CURRENCY = "$"
Config.MAX_LEVEL = 5
Config.BASE_VALUE = 5 -- valeur du tout premier billet
Config.VALUE_GROWTH = 1.45 -- chaque amélioration de qualité multiplie la valeur par ça

-- Équipements. quality = true : chaque niveau donne +4 % de réalisme (5 x 5 x 4 = 100 %).
-- names[1] est le matériel de départ (niveau 0).
Config.Lines = {
	{
		id = "presse", title = "Presse", icon = "🖨️", quality = true, base = 60, growth = 24,
		color = Color3.fromRGB(74, 144, 226),
		names = { "Feutres d'écolier", "Vieille imprimante", "Imprimante laser", "Presse à rouleaux", "Presse industrielle", "Presse quantique" },
	},
	{
		id = "papier", title = "Papier", icon = "📄", quality = true, base = 40, growth = 24,
		color = Color3.fromRGB(240, 196, 92),
		names = { "Feuille de cahier", "Papier blanc", "Papier épais", "Papier texturé", "Papier de luxe", "Papier légendaire" },
	},
	{
		id = "encre", title = "Encre", icon = "🎨", quality = true, base = 90, growth = 24,
		color = Color3.fromRGB(226, 84, 122),
		names = { "Jus de betterave", "Encre à stylo", "Encre couleur", "Encre brillante", "Encre changeante", "Encre arc-en-ciel" },
	},
	{
		id = "gravure", title = "Gravure", icon = "✒️", quality = true, base = 160, growth = 24,
		color = Color3.fromRGB(150, 110, 230),
		names = { "Dessin à main levée", "Pochoir en carton", "Tampon en bois", "Plaque de cuivre", "Plaque d'acier", "Plaque de diamant" },
	},
	{
		id = "hologramme", title = "Hologramme", icon = "✨", quality = true, base = 300, growth = 24,
		color = Color3.fromRGB(64, 210, 200),
		names = { "Aucun", "Autocollant brillant", "Bande dorée", "Reflet animé", "Hologramme 3D", "Hologramme cosmique" },
	},
	{
		id = "stockage", title = "Stockage", icon = "📦", quality = false, base = 80, growth = 20,
		color = Color3.fromRGB(196, 138, 84),
		names = { "Sac en papier", "Sac à dos", "Mallette", "Coffre", "Grand coffre", "Chambre forte" },
	},
	{
		id = "livreur", title = "Livreur", icon = "🛵", quality = false, base = 400, growth = 20,
		color = Color3.fromRGB(104, 200, 104),
		names = { "Personne", "Cousin à vélo", "Scooter", "Camionnette", "Camion", "Flotte de camions" },
	},
	{
		id = "avocat", title = "Avocat", icon = "⚖️", quality = false, base = 250, growth = 20,
		color = Color3.fromRGB(230, 120, 70),
		names = { "Aucun", "Étudiant en droit", "Avocat stressé", "Avocat malin", "Cabinet réputé", "Star du barreau" },
	},
}

Config.LineById = {}
for _, line in ipairs(Config.Lines) do
	Config.LineById[line.id] = line
end

Config.PrintInterval = { 1.6, 1.2, 0.9, 0.7, 0.5, 0.35 } -- secondes par billet
Config.Capacity = { 20, 35, 60, 100, 160, 250 } -- caisse ET sac
Config.HAND_COOLDOWN = 0.35
Config.DELIVERY = 0.12 -- part de la production vendue par niveau de livreur
Config.LAWYER = 0.1 -- suspicion en moins par niveau d'avocat

-- Les billets, du plus moche au plus réaliste. at = réalisme minimum (%).
Config.Tiers = {
	{ at = 0, name = "Gribouillis au feutre", color = Color3.fromRGB(230, 90, 80) },
	{ at = 12, name = "Dessin appliqué", color = Color3.fromRGB(235, 140, 60) },
	{ at = 24, name = "Photocopie ratée", color = Color3.fromRGB(150, 150, 150) },
	{ at = 40, name = "Billet de jeu de société", color = Color3.fromRGB(240, 130, 180) },
	{ at = 56, name = "Imitation correcte", color = Color3.fromRGB(110, 190, 110) },
	{ at = 72, name = "Travail de pro", color = Color3.fromRGB(60, 170, 150) },
	{ at = 88, name = "Presque parfait", color = Color3.fromRGB(90, 140, 240) },
	{ at = 100, name = "Indétectable", color = Color3.fromRGB(255, 200, 60) },
}

-- Clients : plus ils paient, plus ils sont exigeants et plus ils attirent la police.
Config.Buyers = {
	{ id = "gamin", name = "Kévin, 8 ans", shop = "BAC À SABLE", min = 0, mult = 1, heat = 14, color = Color3.fromRGB(255, 190, 70) },
	{ id = "epicier", name = "L'épicier myope", shop = "ÉPICERIE", min = 20, mult = 1.6, heat = 22, color = Color3.fromRGB(100, 190, 100) },
	{ id = "club", name = "Le videur", shop = "BOÎTE DE NUIT", min = 44, mult = 2.4, heat = 30, color = Color3.fromRGB(200, 80, 220) },
	{ id = "casino", name = "Le croupier", shop = "CASINO", min = 68, mult = 3.5, heat = 38, color = Color3.fromRGB(220, 60, 60) },
	{ id = "banque", name = "Le banquier", shop = "BANQUE", min = 92, mult = 5, heat = 46, color = Color3.fromRGB(80, 130, 220) },
}

Config.HEAT_MAX = 100
Config.HEAT_DECAY = 0.2 -- par seconde
Config.RAID_TIME = 30 -- secondes à tenir si on ne rentre pas à l'entrepôt
Config.RAID_FINE = 0.15 -- part de l'argent perdue si attrapé
Config.POLICE_SPEED = 25
Config.WALK_SPEED = 20

export type Levels = { [string]: number }

function Config.newLevels(): Levels
	local levels: Levels = {}
	for _, line in ipairs(Config.Lines) do
		levels[line.id] = 0
	end
	return levels
end

function Config.quality(levels: Levels): number
	local sum = 0
	for _, line in ipairs(Config.Lines) do
		if line.quality then
			sum += levels[line.id] or 0
		end
	end
	return sum
end

function Config.realism(levels: Levels): number
	return Config.quality(levels) * 4
end

function Config.tier(realism: number): number
	local best = 1
	for i, tier in ipairs(Config.Tiers) do
		if realism >= tier.at then
			best = i
		end
	end
	return best
end

function Config.billValue(levels: Levels, rebirths: number): number
	return math.floor(Config.BASE_VALUE * Config.VALUE_GROWTH ^ Config.quality(levels)) * (1 + rebirths)
end

-- Prix du prochain niveau, ou nil si déjà au maximum.
function Config.cost(id: string, level: number): number?
	local line = Config.LineById[id]
	if not line or level >= Config.MAX_LEVEL then
		return nil
	end
	local raw = line.base * line.growth ^ level
	local step = 10 ^ math.max(0, math.floor(math.log10(raw)) - 1)
	return math.floor(raw / step + 0.5) * step
end

function Config.interval(levels: Levels): number
	return Config.PrintInterval[levels.presse + 1]
end

function Config.capacity(levels: Levels): number
	return Config.Capacity[levels.stockage + 1]
end

-- Billets par seconde vendus tout seuls.
function Config.deliveryRate(levels: Levels): number
	return levels.livreur * Config.DELIVERY / Config.interval(levels)
end

-- Suspicion ajoutée par une vente. Des billets plus réalistes que nécessaire rassurent.
function Config.heatGain(buyer, levels: Levels, count: number): number
	local surplus = Config.realism(levels) - buyer.min
	local trust = math.clamp(1 - surplus / 80, 0.35, 1)
	local lawyer = 1 - Config.LAWYER * levels.avocat
	local fill = math.clamp(count / Config.capacity(levels), 0.25, 1)
	return buyer.heat * trust * lawyer * fill
end

function Config.effect(id: string, level: number): string
	if id == "stockage" then
		return `{Config.Capacity[level + 1]} billets max`
	elseif id == "livreur" then
		return `{math.round(level * Config.DELIVERY * 100)} % vendus tout seuls`
	elseif id == "avocat" then
		return `-{math.round(level * Config.LAWYER * 100)} % de suspicion`
	elseif id == "presse" then
		return `{string.format("%.1f", 1 / Config.PrintInterval[level + 1])} billet/s, {level * 4} % réalisme`
	end
	return `{level * 4} % réalisme`
end

local SUFFIXES = { "", "K", "M", "B", "T", "Qa", "Qi" }
function Config.format(n: number): string
	n = math.floor(n)
	if n < 1000 then
		return tostring(n)
	end
	local i = math.min(math.floor(math.log10(n) / 3), #SUFFIXES - 1)
	local v = math.floor(n / 1000 ^ i * 100) / 100
	local text = string.format(if v >= 100 then "%.0f" elseif v >= 10 then "%.1f" else "%.2f", v)
	return text .. SUFFIXES[i + 1]
end

function Config.money(n: number): string
	return Config.format(n) .. " " .. Config.CURRENCY
end

return Config
