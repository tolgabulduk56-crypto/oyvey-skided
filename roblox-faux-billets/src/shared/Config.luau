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

-- Bases : chaque base autorise un niveau d'équipement plus haut. half = demi-largeur en studs.
Config.Bases = {
	{ name = "Garage", icon = "🚗", limit = 2, cost = 0, half = 22, height = 12 },
	{ name = "Maison", icon = "🏠", limit = 3, cost = 15000, half = 25, height = 14 },
	{ name = "Entrepôt", icon = "🏭", limit = 4, cost = 400000, half = 28, height = 16 },
	{ name = "Base secrète", icon = "🛰️", limit = 5, cost = 6000000, half = 28, height = 18 },
}

-- Plan de la ville. L'avenue commerçante suit l'axe X (z = 0), les deux rues
-- résidentielles sont à z = +90 et -90, reliées par les rues transversales.
Config.PlotSpots = {
	Vector3.new(0, 0, 132), Vector3.new(0, 0, -132), Vector3.new(-90, 0, 132),
	Vector3.new(90, 0, -132), Vector3.new(90, 0, 132), Vector3.new(-90, 0, -132),
}
Config.BuyerSpots = { -- même ordre que Config.Buyers
	Vector3.new(0, 0, 34), Vector3.new(-90, 0, 34), Vector3.new(90, 0, 34), Vector3.new(90, 0, -34), Vector3.new(0, 0, -34),
}
Config.AirportSpot = Vector3.new(-90, 0, -34)
Config.CrossStreets = { -135, -45, 45, 135 }

-- Rue transversale la plus courte pour aller de fromX à toX
function Config.streetBetween(fromX: number, toX: number): number
	local street, best = 0, math.huge
	for _, x in ipairs(Config.CrossStreets) do
		local cost = math.abs(fromX - x) + math.abs(toX - x)
		if cost < best then
			street, best = x, cost
		end
	end
	return street
end

-- Tout regarde vers l'avenue
function Config.facing(spot: Vector3): CFrame
	return CFrame.lookAt(spot, Vector3.new(spot.X, 0, 0))
end

-- Téléphone : des contrebandiers proposent d'acheter un lot à un point de rendez-vous
Config.DealSpots = { -- look : la rue que le contact regarde
	{ name = "Arrière-cour nord", pos = Vector3.new(200, 0, 75), look = 90 },
	{ name = "Arrière-cour sud", pos = Vector3.new(-200, 0, -75), look = -90 },
	{ name = "Bout de l'avenue est", pos = Vector3.new(244, 0, 24), look = 0 },
	{ name = "Bout de l'avenue ouest", pos = Vector3.new(-244, 0, -24), look = 0 },
	{ name = "Ruelle du centre", pos = Vector3.new(-28, 0, 36), look = 0 },
}
Config.Contacts = {
	{ name = "Le Renard", icon = "🦊", color = Color3.fromRGB(240, 130, 60) },
	{ name = "Madame X", icon = "🕶️", color = Color3.fromRGB(200, 90, 180) },
	{ name = "Le Fantôme", icon = "👻", color = Color3.fromRGB(150, 160, 210) },
	{ name = "Capitaine Sardine", icon = "⚓", color = Color3.fromRGB(70, 150, 210) },
	{ name = "Docteur Zéro", icon = "🧪", color = Color3.fromRGB(90, 200, 130) },
	{ name = "La Fouine", icon = "🐾", color = Color3.fromRGB(190, 150, 100) },
}
Config.OfferLines = {
	"J'ai besoin d'un lot, vite.", "Pas de questions, je paie bien.", "Mon bateau part ce soir.",
	"On m'a parlé de toi...", "Viens seul au rendez-vous.", "Gros client, sois à l'heure.",
}
-- Confiance 1 à 3 : moins on peut faire confiance, mieux ça paie, plus il y a de pièges
Config.Trust = {
	{ label = "Louche", bonus = 1.9, trap = 0.3 },
	{ label = "Correct", bonus = 1.5, trap = 0.1 },
	{ label = "Fiable", bonus = 1.25, trap = 0 },
}
Config.OFFER_MAX = 3
Config.OFFER_EVERY = 35 -- secondes entre deux messages
Config.OFFER_TIME = 90 -- temps pour répondre
Config.DEAL_TIME = 180 -- temps pour livrer
Config.DEAL_HEAT = 12
Config.HAGGLE_CHANCE = 0.55
Config.HAGGLE_BONUS = 1.25

function Config.dealFrame(index: number): CFrame
	local spot = Config.DealSpots[index]
	return CFrame.lookAt(spot.pos, Vector3.new(spot.pos.X, 0, spot.look))
end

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
Config.POLICE_START = 75 -- distance de départ de la voiture
Config.RAID_FINE = 0.15 -- part de l'argent perdue si attrapé
Config.POLICE_SPEED = 24
Config.WALK_SPEED = 20

-- Billets en or : chance par billet ramassé ou dessiné, et valeur en billets normaux
Config.GOLD_CHANCE = 0.02
Config.GOLD_HAND_CHANCE = 0.05
Config.GOLD_VALUE = 10

-- Heure de pointe : un client paie double pendant un moment
Config.RUSH_EVERY = 180
Config.RUSH_TIME = 60
Config.RUSH_MULT = 2

-- Gains pendant l'absence : le livreur continue à 25 %, 4 heures au plus
Config.OFFLINE_SHARE = 0.25
Config.OFFLINE_MAX = 4 * 3600
Config.DAILY_MAX = 7 -- le cadeau du jour grandit jusqu'au 7e jour de suite

-- Missions : 3 en même temps, remplacées dès qu'elles sont finies
Config.Missions = {
	vendre = { icon = "💵", text = "Vends %s billets" },
	dessiner = { icon = "✏️", text = "Dessine %s billets" },
	ameliorer = { icon = "🔧", text = "Achète %s améliorations" },
	gagner = { icon = "💰", text = "Gagne %s $" },
	pointe = { icon = "🔥", text = "Vends à l'heure de pointe" },
	contrat = { icon = "📱", text = "Honore %s contrats" },
	semer = { icon = "🚓", text = "Sème la police" },
}
Config.FirstMissions = { "vendre", "dessiner", "ameliorer" }

export type Levels = { [string]: number }

function Config.newLevels(): Levels
	local levels: Levels = {}
	for _, line in ipairs(Config.Lines) do
		levels[line.id] = 0
	end
	levels.base = 0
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

function Config.maxLevel(id: string): number
	return if id == "base" then #Config.Bases - 1 else Config.MAX_LEVEL
end

-- La base actuelle bloque-t-elle le prochain niveau ? Renvoie la base à acheter.
function Config.blockedBy(id: string, level: number, base: number): string?
	if id == "base" or level >= Config.MAX_LEVEL or level < Config.Bases[base + 1].limit then
		return nil
	end
	return Config.Bases[base + 2].name
end

-- Prix du prochain niveau, ou nil si déjà au maximum.
function Config.cost(id: string, level: number): number?
	if id == "base" then
		local nextBase = Config.Bases[level + 2]
		return if nextBase then nextBase.cost else nil
	end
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
	if id == "base" then
		return `Matériel jusqu'au niveau {Config.Bases[level + 1].limit}`
	elseif id == "stockage" then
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

export type Offer = {
	id: number, contact: number, line: number, trust: number, spot: number,
	count: number, price: number, ends: number, haggled: boolean,
}
export type Mission = { kind: string, goal: number, done: number, reward: number }

-- Une cargaison = un sac plein vendu au prix de base : sert à calibrer les récompenses.
function Config.cargo(levels: Levels, rebirths: number): number
	return Config.capacity(levels) * Config.billValue(levels, rebirths)
end

function Config.newMission(kind: string, levels: Levels, rebirths: number): Mission
	local goal = 1
	if kind == "vendre" then
		goal = Config.capacity(levels) * 2
	elseif kind == "dessiner" then
		goal = 15
	elseif kind == "contrat" then
		goal = 2
	elseif kind == "ameliorer" then
		goal = 3
	elseif kind == "gagner" then
		goal = Config.cargo(levels, rebirths) * 4
	end
	return { kind = kind, goal = goal, done = 0, reward = Config.cargo(levels, rebirths) }
end

-- Une vieille mission reste intéressante : la récompense suit la richesse du joueur.
function Config.missionReward(m: Mission, levels: Levels, rebirths: number): number
	return math.max(m.reward, Config.cargo(levels, rebirths))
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
