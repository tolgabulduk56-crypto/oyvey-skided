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
		id = "presse", title = "Presse", icon = "🖨️", quality = true, base = 60, growth = 38,
		color = Color3.fromRGB(74, 144, 226),
		names = { "Petite imprimante", "Grosse imprimante", "Imprimante laser", "Presse à rouleaux", "Presse industrielle", "Presse quantique" },
	},
	{
		id = "papier", title = "Papier", icon = "📄", quality = true, base = 40, growth = 38,
		color = Color3.fromRGB(240, 196, 92),
		names = { "Feuille de cahier", "Papier blanc", "Papier épais", "Papier texturé", "Papier de luxe", "Papier légendaire" },
	},
	{
		id = "encre", title = "Encre", icon = "🎨", quality = true, base = 90, growth = 38,
		color = Color3.fromRGB(226, 84, 122),
		names = { "Jus de betterave", "Encre à stylo", "Encre couleur", "Encre brillante", "Encre changeante", "Encre arc-en-ciel" },
	},
	{
		id = "gravure", title = "Gravure", icon = "✒️", quality = true, base = 160, growth = 38,
		color = Color3.fromRGB(150, 110, 230),
		names = { "Dessin à main levée", "Pochoir en carton", "Tampon en bois", "Plaque de cuivre", "Plaque d'acier", "Plaque de diamant" },
	},
	{
		id = "hologramme", title = "Hologramme", icon = "✨", quality = true, base = 300, growth = 38,
		color = Color3.fromRGB(64, 210, 200),
		names = { "Aucun", "Autocollant brillant", "Bande dorée", "Reflet animé", "Hologramme 3D", "Hologramme cosmique" },
	},
	{
		id = "stockage", title = "Stockage", icon = "📦", quality = false, base = 80, growth = 32,
		color = Color3.fromRGB(196, 138, 84),
		names = { "Sac en papier", "Sac à dos", "Mallette", "Coffre", "Grand coffre", "Chambre forte" },
	},
	{
		id = "livreur", title = "Livreur", icon = "🛵", quality = false, base = 400, growth = 32,
		color = Color3.fromRGB(104, 200, 104),
		names = { "Personne", "Cousin à vélo", "Scooter", "Camionnette", "Camion", "Flotte de camions" },
	},
	{
		id = "avocat", title = "Avocat", icon = "⚖️", quality = false, base = 250, growth = 32,
		color = Color3.fromRGB(230, 120, 70),
		names = { "Aucun", "Étudiant en droit", "Avocat stressé", "Avocat malin", "Cabinet réputé", "Star du barreau" },
	},
}

-- Bases : chaque base autorise un niveau d'équipement plus haut. half = demi-largeur en studs,
-- back = profondeur derrière le centre (la façade est toujours à 24 studs devant).
Config.Bases = {
	{ name = "Garage", icon = "🚗", limit = 2, cost = 0, half = 22, back = 24, height = 12 },
	{ name = "Maison", icon = "🏠", limit = 3, cost = 50000, half = 25, back = 24, height = 14 },
	{ name = "Entrepôt", icon = "🏭", limit = 4, cost = 5000000, half = 40, back = 80, height = 24 },
	{ name = "Base secrète", icon = "🛰️", limit = 5, cost = 250000000, half = 40, back = 80, height = 26 },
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

-- La vallée : une route en boucle autour de tout, et les routes qui la relient à la ville,
-- au vieux village (ouest, après le pont), au lotissement en cercle (sud) et à la ferme (nord).
Config.Roads = {
	{ closed = true, points = {
		{ 420, 0 }, { 468, -170 }, { 440, -330 }, { 300, -500 }, { 60, -470 }, { -150, -440 }, { -350, -495 }, { -535, -440 }, { -592, -230 },
		{ -604, 0 }, { -590, 200 }, { -545, 370 }, { -390, 465 }, { -190, 470 }, { 50, 562 }, { 240, 535 }, { 400, 430 }, { 478, 220 },
	} },
	{ points = { { 262, 0 }, { 420, 0 } } },
	{ points = { { -262, 0 }, { -604, 0 } } },
	{ points = { { 262, 90 }, { 350, 92 }, { 455, 115 } } },
	{ points = { { 262, -90 }, { 350, -92 }, { 450, -100 } } },
	{ points = { { -262, 90 }, { -298, 82 }, { -318, 45 }, { -322, 0 } } },
	{ points = { { -262, -90 }, { -298, -82 }, { -318, -45 }, { -322, 0 } } },
	{ points = { { -500, -98 }, { -500, 98 } } },
	{ closed = true, points = { { 122, 420 }, { 104, 464 }, { 60, 482 }, { 16, 464 }, { -2, 420 }, { 16, 376 }, { 60, 358 }, { 104, 376 } } },
	{ points = { { 16, 464 }, { 104, 376 } } },
	{ points = { { 122, 420 }, { 200, 424 }, { 300, 470 }, { 340, 482 } } },
	{ points = { { 250, -492 }, { 246, -440 }, { 262, -390 } } },
}
-- Lac, rivière, étang : points suivis (x, z) avec leur demi-largeur
Config.Water = { { -430, -330, 88 }, { -412, -215, 24 }, { -385, -130, 18 }, { -368, -50, 17 }, { -370, 50, 17 }, { -396, 150, 20 }, { -436, 230, 26 }, { -446, 300, 56 } }
-- Lingots cachés dans la vallée (x, z) : chacun augmente pour toujours la valeur des billets
Config.INGOT_BONUS = 0.02
Config.Ingots = {
	{ -366, -330 }, { -404, -22 }, { 334, -432 }, { 60, 298 }, { -578, 112 }, { -446, 368 },
	{ 610, -40 }, { 380, -470 }, { -230, -560 }, { -250, 560 }, { 330, 300 }, { -620, -300 },
}
Config.City = Vector3.new(272, 0, 232) -- demi-tailles de la ville
Config.RIVER_X = -369 -- le pont est là, dans l'axe de l'avenue

-- Points régulièrement espacés le long d'une route courbe
function Config.roadPath(index: number, step: number): { Vector3 }
	local road = Config.Roads[index]
	local pts = road.points
	local n = #pts
	local function at(i: number): Vector3
		local p = pts[if road.closed then (i - 1) % n + 1 else math.clamp(i, 1, n)]
		return Vector3.new(p[1], 0, p[2])
	end
	local path = { at(1) }
	local last = at(1)
	for i = 1, if road.closed then n else n - 1 do
		local a, b, c, d = at(i - 1), at(i), at(i + 1), at(i + 2)
		for k = 1, 40 do
			local t = k / 40
			local p = (b * 2 + (c - a) * t + (a * 2 - b * 5 + c * 4 - d) * t * t + (b * 3 - a - c * 3 + d) * t * t * t) * 0.5
			while (p - last).Magnitude >= step do
				last += (p - last).Unit * step
				table.insert(path, last)
			end
		end
	end
	if (at(if road.closed then 1 else n) - last).Magnitude > 1 then
		table.insert(path, at(if road.closed then 1 else n))
	end
	return path
end

-- Course sur la route qui fait le tour de la vallée
Config.RACE_GATES = 12
Config.RACE_COOLDOWN = 300 -- secondes entre deux récompenses
function Config.raceGates(): ({ Vector3 }, number)
	local path = Config.roadPath(1, 20)
	local gates = {}
	for i = 1, Config.RACE_GATES do
		gates[i] = path[(math.floor((i - 1) * #path / Config.RACE_GATES) + 10) % #path + 1] -- départ loin des carrefours
	end
	return gates, #path * 20
end
-- vitesse moyenne demandée et récompense, en sacs pleins
Config.Medals = {
	{ name = "Or", icon = "🥇", speed = 56, reward = 2 },
	{ name = "Argent", icon = "🥈", speed = 41, reward = 1 },
	{ name = "Bronze", icon = "🥉", speed = 25, reward = 0.5 },
}

-- Météo, la même pour tous : elle ne dépend que de l'heure du serveur
Config.WEATHER_TIME = 240
Config.RAIN_HEAT = 0.8 -- sous la pluie, on se fait moins remarquer
function Config.raining(now: number): boolean
	return (now // Config.WEATHER_TIME * 37 + 50) % 100 < 28
end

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
	-- hors de la ville : plus loin, mais mieux payé
	{ name = "Ponton du lac", pos = Vector3.new(-314, 0, -326), look = -300, far = 1.3 },
	{ name = "Vieux village", pos = Vector3.new(-478, 0, 58), look = 0, far = 1.35 },
	{ name = "Lotissement", pos = Vector3.new(74, 0, 436), look = 400, far = 1.35 },
	{ name = "La ferme", pos = Vector3.new(282, 0, -372), look = -400, far = 1.4 },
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

-- Achats en plusieurs exemplaires. limits = maximum selon la base (garage, maison, entrepôt, secrète)
Config.Counters = {
	imprimantes = { title = "Imprimante en plus", icon = "🖨️", limits = { 1, 2, 4, 6 }, base = 150, growth = 6 },
	imprimeurs = { title = "Imprimeur", icon = "👷", limits = { 0, 0, 4, 8 }, base = 120000, growth = 1.6 },
	magasinier = { title = "Magasinier", icon = "📋", limits = { 0, 0, 1, 1 }, base = 150000, growth = 1 },
	reglages = { title = "Réglages fins", icon = "🎛️", limits = { 10, 20, 35, 50 }, base = 200, growth = 1.38 },
	trottinette = { title = "Véhicule", icon = "🛵", limits = { 1, 2, 3, 3 }, base = 400, growth = 150 },
	guetteurs = { title = "Guetteur", icon = "👀", limits = { 0, 0, 1, 2 }, base = 250000, growth = 4 },
	-- commerces de la vallée : ils remplissent leur caisse, à relever sur place
	lavage = { title = "Lavage auto", icon = "🚿", limits = { 0, 3, 5, 5 }, base = 25000, growth = 1.5 },
	pizzeria = { title = "Pizzeria", icon = "🍕", limits = { 0, 0, 3, 5 }, base = 600000, growth = 1.5 },
	marche = { title = "Marché fermier", icon = "🥕", limits = { 0, 0, 3, 5 }, base = 4000000, growth = 1.5 },
	hotel = { title = "Hôtel du lac", icon = "🏨", limits = { 0, 0, 0, 5 }, base = 60000000, growth = 1.5 },
}
-- payback : minutes pour se rembourser ; look : point que la façade regarde
Config.Fronts = {
	{ id = "lavage", payback = 20, pos = Vector3.new(340, 0, 34), look = Vector3.new(340, 0, 0), color = Color3.fromRGB(80, 170, 230) },
	{ id = "pizzeria", payback = 25, pos = Vector3.new(-420, 0, 30), look = Vector3.new(-420, 0, 0), color = Color3.fromRGB(214, 74, 60) },
	{ id = "marche", payback = 40, pos = Vector3.new(280, 0, -442), look = Vector3.new(246, 0, -442), color = Color3.fromRGB(110, 180, 80) },
	{ id = "hotel", payback = 60, pos = Vector3.new(-276, 0, -330), look = Vector3.new(-318, 0, -330), color = Color3.fromRGB(196, 150, 230) },
}
Config.TILL_MINUTES = 12 -- la caisse déborde après ce temps
Config.PRINTER_BONUS = 0.15 -- vitesse en plus par imprimante d'appoint
Config.WORKER_BONUS = 0.1 -- vitesse en plus par imprimeur
Config.TUNE_BONUS = 0.03 -- valeur en plus par réglage
Config.REBIRTH_COST = 0.6 -- prix du matériel en plus à chaque changement d'identité

-- Difficulté -------------------------------------------------------------------
Config.TIRED = 0.1 -- un client paie 10 % de moins à chaque vente rapprochée
Config.TIRED_MAX = 4
Config.TIRED_TIME = 40 -- secondes pour qu'il oublie une vente
Config.WANTED_MAX = 5 -- étoiles de recherche : +1 par descente
Config.WANTED_HEAT = 0.08 -- suspicion en plus par étoile
Config.WANTED_FINE = 0.03 -- amende en plus par étoile
Config.WANTED_TIME = 300 -- secondes pour perdre une étoile
Config.BREAK_BASE = 1 -- pannes à partir de la maison
Config.BREAK_MIN = 420 -- secondes de production entre deux pannes
Config.BREAK_MAX = 780
Config.FIXER_WAIT = 12 -- le réparateur arrive après ce délai
Config.FIXER_WORK = 6 -- durée de la réparation
Config.FIXER_PRICE = 0.15 -- son prix, en part d'un sac plein

-- Rang affiché sur la base, selon le nombre d'identités
Config.Ranks = {
	{ at = 0, name = "Petit faussaire" }, { at = 1, name = "Faussaire" }, { at = 3, name = "Artisan de l'ombre" }, { at = 5, name = "Trafiquant" },
	{ at = 8, name = "Chef de réseau" }, { at = 12, name = "Parrain" }, { at = 17, name = "Baron de Bloxie" }, { at = 23, name = "Fantôme" },
	{ at = 30, name = "Légende" },
}
Config.LOOKOUT = 0.15 -- suspicion en moins par guetteur
Config.WAGE = 0.012 -- salaire par employé et par minute, en part d'un sac plein
Config.WAGE_EVERY = 60
Config.Rides = { -- véhicules, dans l'ordre d'achat (interdits pendant une descente de police)
	{ name = "Trottinette", icon = "🛴", speed = 34 },
	{ name = "Moto", icon = "🏍️", speed = 50 },
	{ name = "Voiture de sport", icon = "🏎️", speed = 68 },
}

-- Jour et nuit : la nuit, la police est moins attentive
Config.DAY_TIME = 420 -- durée du jour en secondes
Config.NIGHT_TIME = 240
Config.NIGHT_HEAT = 0.7 -- suspicion multipliée par 0,7 la nuit

-- Cadeaux de présence : minutes de jeu dans la journée, et récompense en sacs pleins
Config.Gifts = {
	{ at = 3, cargos = 1 }, { at = 8, cargos = 2 }, { at = 15, cargos = 3 }, { at = 25, cargos = 4 }, { at = 40, cargos = 6 },
}

-- Talents : un point par changement d'identité, gardés pour toujours
Config.TALENT_MAX = 5
Config.Talents = {
	{ key = "talVitesse", icon = "⚡", name = "Mains rapides", text = "+%d %% de vitesse", per = 10 },
	{ key = "talSac", icon = "🎒", name = "Grandes poches", text = "+%d %% de sac et de caisse", per = 10 },
	{ key = "talDiscret", icon = "🥷", name = "Discrétion", text = "-%d %% de suspicion", per = 8 },
	{ key = "talChance", icon = "🍀", name = "Chanceux", text = "+%d %% de billets en or", per = 40 },
	{ key = "talValeur", icon = "💎", name = "Beau parleur", text = "+%d %% de valeur", per = 10 },
	{ key = "talDepart", icon = "🧳", name = "Économies", text = "Commence avec %s", per = 0 },
}
Config.StartCash = { 0, 500, 2500, 10000, 40000, 150000 } -- selon le talent Économies

-- Mallettes perdues en ville : la première personne sur place gagne un sac plein
Config.LOOT_EVERY = 120
Config.LOOT_TIME = 75
Config.LootSpots = {}
for _, x in ipairs({ -185, -140, -62, 62, 140, 185 }) do
	for _, z in ipairs({ -102, -23, 23, 102 }) do
		table.insert(Config.LootSpots, Vector3.new(x, 0, z))
	end
end
for _, p in ipairs({ { -500, 40 }, { 60, 380 }, { 262, -384 }, { -330, -330 } }) do -- et dans la vallée
	table.insert(Config.LootSpots, Vector3.new(p[1], 0, p[2]))
end

-- Peinture des murs de la base (la première garde la couleur d'origine)
Config.Paints = {
	{ name = "D'origine" }, { name = "Bleu", color = Color3.fromRGB(80, 130, 200) }, { name = "Vert", color = Color3.fromRGB(90, 160, 100) },
	{ name = "Rose", color = Color3.fromRGB(230, 140, 175) }, { name = "Violet", color = Color3.fromRGB(130, 95, 190) },
	{ name = "Blanc", color = Color3.fromRGB(235, 235, 235) }, { name = "Noir", color = Color3.fromRGB(45, 45, 52) },
	{ name = "Or", color = Color3.fromRGB(230, 180, 60), vip = true },
}

-- Succès : cinq paliers chacun, récompense en sacs pleins
Config.TrophyRewards = { 2, 4, 8, 14, 25 }
Config.Trophies = {
	{ kind = "vendre", icon = "💵", name = "Grossiste", text = "billets vendus", goals = { 200, 2000, 15000, 100000, 1000000 } },
	{ kind = "dessiner", icon = "✏️", name = "Artiste", text = "billets dessinés", goals = { 30, 150, 600, 2000, 6000 } },
	{ kind = "ameliorer", icon = "🔧", name = "Bricoleur", text = "achats", goals = { 10, 50, 150, 500, 2000 } },
	{ kind = "contrat", icon = "📱", name = "Négociateur", text = "contrats honorés", goals = { 3, 12, 40, 150, 500 } },
	{ kind = "semer", icon = "🚓", name = "Insaisissable", text = "descentes semées", goals = { 1, 5, 20, 60, 200 } },
	{ kind = "or", icon = "⭐", name = "Chercheur d'or", text = "billets en or", goals = { 5, 50, 300, 2000, 12000 } },
	{ kind = "pointe", icon = "🔥", name = "Opportuniste", text = "ventes à l'heure de pointe", goals = { 2, 10, 40, 120, 400 } },
	{ kind = "course", icon = "🏁", name = "Pilote", text = "médailles gagnées", goals = { 1, 5, 15, 40, 100 } },
	{ kind = "lingot", icon = "🪙", name = "Explorateur", text = "lingots trouvés", goals = { 1, 3, 6, 9, 12 } },
	{ kind = "caisse", icon = "🏪", name = "Patron", text = "caisses relevées", goals = { 1, 10, 40, 150, 500 } },
	{ kind = "achat", icon = "🛍️", name = "Bon client", text = "achats en faux billets", goals = { 1, 10, 30, 100, 300 } },
	{ kind = "don", icon = "⛲", name = "Généreux", text = "billets lancés", goals = { 20, 300, 3000, 20000, 150000 } },
}

-- Fournitures : chaque billet imprimé use 1 feuille et 1 dose d'encre
Config.Supplies = {
	feuilles = { title = "Feuilles", icon = "📄", share = 0.06 },
	cartouches = { title = "Encre", icon = "🎨", share = 0.06 },
}
Config.START_SUPPLIES = 60
Config.PACKS_MAX = 5 -- réserve maximum, en paquets

-- Temps de livraison en secondes
Config.DeliveryTimes = { 6, 12, 20, 30, 45 } -- machines, selon le niveau commandé
Config.SUPPLY_TIME = 12
Config.PRINTER_TIME = 15

-- GAMEPASS : crée-les sur create.roblox.com puis remplace chaque id = 0 par le vrai numéro.
-- Tant que l'id vaut 0, le bouton affiche « Bientôt » (et donne le pass gratuitement dans Studio, pour tester).
Config.Passes = {
	{ key = "passVip", id = 0, name = "VIP", icon = "👑", desc = "+25 % d'argent, livraisons x2, cadeau x2" },
	{ key = "passArgent", id = 0, name = "Argent x2", icon = "💰", desc = "Chaque billet vaut le double" },
	{ key = "passTurbo", id = 0, name = "Presse turbo", icon = "⚡", desc = "Production +50 %" },
	{ key = "passSac", id = 0, name = "Sac géant", icon = "🎒", desc = "Sac et caisse deux fois plus grands" },
	{ key = "passChance", id = 0, name = "Doigts en or", icon = "🍀", desc = "3 fois plus de billets en or" },
	{ key = "passExpress", id = 0, name = "Livraison express", icon = "🚀", desc = "Tout arrive en 2 secondes" },
	{ key = "passAbsent", id = 0, name = "Travail de nuit", icon = "🌙", desc = "Gains hors ligne x3, jusqu'à 12 h" },
}
-- PRODUITS (achetables plusieurs fois). cargos = nombre de sacs pleins offerts en argent.
Config.Products = {
	{ key = "petit", id = 0, name = "Liasse", icon = "💵", cargos = 5 },
	{ key = "moyen", id = 0, name = "Mallette", icon = "💼", cargos = 20 },
	{ key = "grand", id = 0, name = "Coffre-fort", icon = "🏦", cargos = 60 },
}

-- Emplacement de départ des machines (x, z, rotation). x = 22 veut dire « contre le mur ».
Config.Stations = {
	presse = { 0, 14, 0 }, papier = { -22, 8, 270 }, encre = { -22, -3, 270 }, livreur = { -22, -15, 270 },
	gravure = { 22, 8, 90 }, hologramme = { 22, -3, 90 }, stockage = { 22, -15, 90 }, avocat = { 15, 18, 0 },
}

-- Ordinateur de la base, sur le bureau à côté de la table de dessin (x, z)
Config.Computer = { -16, 17 }
Config.COMPUTER_RANGE = 16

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
Config.POLICE_FAR = 260 -- hors de la ville, elle part de plus loin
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
Config.OFFLINE_BASE = 0.05 -- même sans livreur, 5 % de la production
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
	for id in pairs(Config.Counters) do
		levels[id] = 0
	end
	-- valeurs temporaires, jamais relues depuis la sauvegarde
	for _, pass in ipairs(Config.Passes) do
		levels[pass.key] = 0
	end
	for _, talent in ipairs(Config.Talents) do
		levels[talent.key] = 0
	end
	levels.greve = 0
	levels.lingots = 0
	levels.cafe = 0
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
	local value = math.floor(Config.BASE_VALUE * Config.VALUE_GROWTH ^ Config.quality(levels)) * (1 + rebirths)
	value = math.floor(value * (1 + levels.talValeur * 0.1) + 0.001)
	value = math.floor(value * (1 + levels.lingots * Config.INGOT_BONUS) + 0.001)
	value = math.floor(value * (1 + levels.reglages * Config.TUNE_BONUS) + 0.001)
	if levels.passArgent > 0 then
		value *= 2
	end
	return if levels.passVip > 0 then math.floor(value * 1.25) else value
end

function Config.maxLevel(id: string): number
	if id == "base" then
		return #Config.Bases - 1
	elseif Config.Counters[id] then
		return Config.Counters[id].limits[#Config.Bases]
	end
	return if Config.LineById[id] then Config.MAX_LEVEL else 0
end

-- La base actuelle bloque-t-elle le prochain niveau ? Renvoie la base à acheter.
function Config.blockedBy(id: string, level: number, base: number): string?
	local counter = Config.Counters[id]
	if counter then
		if level >= counter.limits[#Config.Bases] or level < counter.limits[base + 1] then
			return nil
		end
		for i = base + 2, #Config.Bases do
			if counter.limits[i] > level then
				return Config.Bases[i].name
			end
		end
		return nil
	end
	if id == "base" or level >= Config.MAX_LEVEL or level < Config.Bases[base + 1].limit then
		return nil
	end
	return Config.Bases[base + 2].name
end

-- Prix du prochain niveau, ou nil si déjà au maximum.
function Config.rank(rebirths: number): string
	local name = ""
	for _, rank in ipairs(Config.Ranks) do
		if rebirths >= rank.at then
			name = rank.name
		end
	end
	return name
end

function Config.cost(id: string, level: number, rebirths: number): number?
	local factor = 1 + rebirths * Config.REBIRTH_COST
	if id == "base" then
		local nextBase = Config.Bases[level + 2]
		return if nextBase then nextBase.cost * factor else nil
	end
	local line = Config.Counters[id] or Config.LineById[id]
	if not line or level >= Config.maxLevel(id) then
		return nil
	end
	local raw = line.base * line.growth ^ level * factor
	local step = 10 ^ math.max(0, math.floor(math.log10(raw)) - 1)
	return math.floor(raw / step + 0.5) * step
end

-- Magasins de l'avenue : on y paie avec ses faux billets, si le vendeur ne remarque rien
Config.Shops = {
	{ name = "Supérette", clerk = "Momo", icon = "🛒", pos = Vector3.new(166, 0, 20), color = Color3.fromRGB(70, 170, 110), checks = { 1, 1, 2 }, items = {
		{ id = "sandwich", icon = "🥪", name = "Sandwich", text = "Tu cours 15 % plus vite pendant 3 minutes", share = 0.15, time = 180 },
		{ id = "cafe", icon = "☕", name = "Café", text = "Tes machines vont 25 % plus vite pendant 3 minutes", share = 0.2, time = 180 },
		{ id = "donut", icon = "🍩", name = "Donuts", text = "La suspicion redescend 3 fois plus vite pendant 3 minutes", share = 0.15, time = 180 },
	} },
	{ name = "Boutique de mode", clerk = "Mme Rosa", icon = "👕", pos = Vector3.new(-166, 0, 20), color = Color3.fromRGB(214, 100, 170), checks = { 1, 2, 3 }, items = {
		{ id = "casquette", icon = "🧢", name = "Casquette", text = "À toi pour toujours. Portée : 5 % de suspicion en moins", share = 0.6, wear = true },
		{ id = "lunettes", icon = "🕶️", name = "Lunettes noires", text = "À toi pour toujours. Portées : 5 % de suspicion en moins", share = 0.8, wear = true },
		{ id = "chapeau", icon = "🎩", name = "Haut-de-forme", text = "À toi pour toujours. Porté : 5 % de suspicion en moins", share = 1, wear = true },
	} },
	{ name = "Électro-Choc", clerk = "Victor", icon = "📻", pos = Vector3.new(166, 0, -20), color = Color3.fromRGB(80, 120, 220), checks = { 2, 3, 4 }, items = {
		{ id = "radio", icon = "📻", name = "Radio police", text = "La police roule 10 % moins vite pendant 5 minutes", share = 0.3, time = 300 },
		{ id = "gadget", icon = "🐦", name = "Pigeon mécanique", text = "Zone verte 2 fois plus large aux contrôles pendant 5 minutes", share = 0.3, time = 300 },
		{ id = "fusees", icon = "🎆", name = "Feu d'artifice", text = "Un beau spectacle : +15 % de popularité", share = 0.4 },
	} },
}
-- Contrôles possibles : tranquille quand le réalisme atteint need
Config.Checks = {
	{ icon = "👀", name = "regarde le billet", need = 10 },
	{ icon = "✏️", name = "sort son stylo détecteur", need = 35 },
	{ icon = "🔦", name = "allume sa lampe UV", need = 60 },
	{ icon = "🤖", name = "le passe à la machine", need = 85 },
}
Config.CHECK_EVERY = 40 -- secondes avant qu'un vendeur change de méthode
Config.CHECK_TIME = 4 -- durée du contrôle
Config.CAUGHT_HEAT = 40
Config.SHOP_BAN = 60 -- secondes sans pouvoir revenir après s'être fait prendre
Config.SHOP_RANGE = 18
Config.SNACK_SPEED = 1.15
Config.WEAR_HEAT = 0.05
function Config.checkOf(shop: number, now: number): number
	local list = Config.Shops[shop].checks
	return list[(now // Config.CHECK_EVERY * 7 + shop) % #list + 1]
end
function Config.checkRisk(check, realism: number): number
	return math.clamp(0.05 + (check.need - realism) * 0.012, 0.05, 0.9)
end
function Config.shopPrice(item, levels: Levels): number
	return math.max(1, math.ceil(Config.capacity(levels) * item.share))
end
-- va-et-vient du curseur, entre 0 et 1
function Config.cursorAt(time: number): number
	local t = math.max(0, time) * 0.8 % 2
	return if t > 1 then 2 - t else t
end

-- Fontaine : lancer des billets rend populaire, mais attire la foule puis la police
Config.THROW_SHARE = 0.1 -- part du sac plein lancée à chaque fois
Config.THROW_CROWD = 8
Config.THROW_FAME = 5
Config.CROWD_GROW = 5 -- par seconde passée près de la fontaine
Config.CROWD_FADE = 12
Config.CROWD_RANGE = 45
Config.FAME_BONUS = 0.003 -- prix de vente en plus par point de popularité
Config.FAME_FADE = 0.11 -- par seconde

-- Argent par minute d'un commerce
function Config.frontRate(front, level: number, rebirths: number): number
	local invested = 0
	for i = 0, level - 1 do
		invested += Config.cost(front.id, i, rebirths) or 0
	end
	return math.floor(invested / front.payback)
end

function Config.interval(levels: Levels): number
	local workers = if levels.greve > 0 then 0 else levels.imprimeurs * Config.WORKER_BONUS
	local speed = (1 + levels.imprimantes * Config.PRINTER_BONUS + workers) * (1 + levels.cafe * 0.25)
	if levels.passTurbo > 0 then
		speed *= 1.5
	end
	return Config.PrintInterval[levels.presse + 1] / (speed * (1 + levels.talVitesse * 0.1))
end

function Config.capacity(levels: Levels): number
	return math.floor(Config.Capacity[levels.stockage + 1] * (if levels.passSac > 0 then 2 else 1) * (1 + levels.talSac * 0.1) + 0.5)
end

-- Billets par seconde vendus tout seuls.
function Config.deliveryRate(levels: Levels): number
	return levels.livreur * Config.DELIVERY / Config.interval(levels)
end

function Config.fixerPrice(levels: Levels, rebirths: number): number
	return math.max(10, math.floor(Config.cargo(levels, rebirths) * Config.FIXER_PRICE))
end

function Config.lookout(levels: Levels): number
	return (1 - (if levels.greve > 0 then 0 else levels.guetteurs * Config.LOOKOUT)) * (1 - levels.talDiscret * 0.08)
end

function Config.workers(levels: Levels): number
	return levels.imprimeurs + levels.magasinier + levels.guetteurs
end

-- Quantité et prix d'un paquet de fournitures
function Config.pack(id: string, levels: Levels, rebirths: number): (number, number)
	local quantity = Config.capacity(levels) * 2
	return quantity, math.ceil(quantity * Config.billValue(levels, rebirths) * Config.Supplies[id].share)
end

function Config.deliveryTime(seconds: number, levels: Levels): number
	if levels.passExpress > 0 then
		return 2
	end
	return if levels.passVip > 0 then seconds / 2 else seconds
end

-- Argent gagné par seconde d'absence : une petite part de la production, un peu plus avec le livreur
function Config.offlineRate(levels: Levels, rebirths: number): number
	local bills = Config.OFFLINE_BASE / Config.interval(levels) + Config.deliveryRate(levels) * Config.OFFLINE_SHARE
	local bonus = (if levels.passVip > 0 then 2 else 1) * (if levels.passAbsent > 0 then 3 else 1)
	return bills * Config.billValue(levels, rebirths) * bonus
end

function Config.offlineMax(levels: Levels): number
	return if levels.passAbsent > 0 then 12 * 3600 else Config.OFFLINE_MAX
end

-- Placement ------------------------------------------------------------------
export type Spot = { number } -- x, z, rotation
export type Layout = { [string]: Spot }

-- Au début, une petite imprimante posée juste derrière la caisse ; ensuite la presse au bout du tapis
function Config.pressZ(level: number): number
	return if level == 0 then -4.5 else 14
end

function Config.isPrinter(id: string): boolean
	return string.match(id, "^imp%d$") ~= nil
end

function Config.spotOf(layout: Layout, id: string, base: number): Spot
	if layout[id] then
		return layout[id]
	end
	local d = Config.Stations[id]
	local wall = Config.Bases[base + 1].half - 6
	return { if math.abs(d[1]) == 22 then math.sign(d[1]) * wall else d[1], d[2], d[3] }
end

-- Le joueur (en coordonnées de la base) est-il à l'intérieur ?
function Config.inBase(p: Vector3, base: number): boolean
	local info = Config.Bases[base + 1]
	return math.abs(p.X) < info.half and p.Z > -24 and p.Z < info.back
end

-- Postes de travail des imprimeurs, au fond du grand entrepôt (x, z)
Config.Desks = { { -10, 36 }, { 10, 36 }, { -26, 36 }, { 26, 36 }, { -10, 54 }, { 10, 54 }, { -26, 54 }, { 26, 54 } }

local function footprint(id: string, spot: Spot): (number, number, number, number)
	local w, d = 8, 7
	if Config.isPrinter(id) then
		w, d = 5, 4
	elseif id == "presse" then
		w, d = 17, 10
	end
	if spot[3] % 180 == 90 then
		w, d = d, w
	end
	return spot[1], spot[2], w, d
end

-- Zones toujours libres : tapis roulant, entrée, table de dessin
local RESERVED = { { 0, 0, 14, 48 }, { 0, -21.5, 22, 5 }, { -13.5, 17, 9, 5 } }

function Config.canPlace(id: string, spot: Spot, base: number, layout: Layout, printers: number): boolean
	local x, z, w, d = footprint(id, spot)
	if math.abs(x) + w / 2 > Config.Bases[base + 1].half - 0.6 or z - d / 2 < -23.4 or z + d / 2 > Config.Bases[base + 1].back - 0.6 then
		return false
	end
	local function hits(ox: number, oz: number, ow: number, od: number): boolean
		return math.abs(x - ox) < (w + ow) / 2 - 0.01 and math.abs(z - oz) < (d + od) / 2 - 0.01
	end
	for _, zone in ipairs(RESERVED) do
		if hits(zone[1], zone[2], zone[3], zone[4]) then
			return false
		end
	end
	if Config.Bases[base + 1].back > 24 then
		for _, desk in ipairs(Config.Desks) do
			if hits(desk[1], desk[2], 9, 9) then
				return false
			end
		end
		if hits(0, 73, 80, 13) then -- étagères et bureau du fond
			return false
		end
	end
	for other in pairs(Config.Stations) do
		if other ~= id and hits(footprint(other, Config.spotOf(layout, other, base))) then
			return false
		end
	end
	for i = 1, printers do
		local other = "imp" .. i
		if other ~= id and layout[other] and hits(footprint(other, layout[other])) then
			return false
		end
	end
	return true
end

-- Suspicion ajoutée par une vente. Des billets plus réalistes que nécessaire rassurent.
function Config.heatGain(buyer, levels: Levels, count: number, wanted: number): number
	local surplus = Config.realism(levels) - buyer.min
	local trust = math.clamp(1 - surplus / 80, 0.35, 1)
	local lawyer = 1 - Config.LAWYER * levels.avocat
	local fill = math.clamp(count / Config.capacity(levels), 0.25, 1)
	return buyer.heat * trust * lawyer * fill * Config.lookout(levels) * (1 + wanted * Config.WANTED_HEAT)
end

function Config.talentText(talent, level: number): string
	local value: any = if talent.per > 0 then level * talent.per else Config.money(Config.StartCash[level + 1])
	return string.format(talent.text, value)
end

-- Points de talent encore libres
function Config.talentPoints(levels: Levels, rebirths: number): number
	local spent = 0
	for _, talent in ipairs(Config.Talents) do
		spent += levels[talent.key]
	end
	return math.max(0, rebirths - spent)
end

-- Client qui paie le mieux, en comptant ceux qui se lassent
function Config.bestBuyer(realism: number, tired: { number }): number
	local best, top = 1, 0
	for i, buyer in ipairs(Config.Buyers) do
		local mult = buyer.mult * (1 - tired[i] * Config.TIRED)
		if realism >= buyer.min and mult > top then
			best, top = i, mult
		end
	end
	return best
end

function Config.effect(id: string, level: number): string
	if id == "base" then
		return `Matériel jusqu'au niveau {Config.Bases[level + 1].limit}`
	elseif id == "imprimantes" then
		return `+{math.round(level * Config.PRINTER_BONUS * 100)} % de vitesse`
	elseif id == "imprimeurs" then
		return `+{math.round(level * Config.WORKER_BONUS * 100)} % de vitesse`
	elseif id == "reglages" then
		return `Niveau {level} : +{math.round(level * Config.TUNE_BONUS * 100)} % de valeur`
	elseif id == "trottinette" then
		local ride = Config.Rides[level]
		return if ride then `{ride.icon} {ride.name} : vitesse {ride.speed}` else "À pied"
	elseif id == "magasinier" then
		return if level > 0 then "Commande et range tout seul" else "Gère feuilles et encre"
	elseif id == "lavage" or id == "pizzeria" or id == "marche" or id == "hotel" then
		return `Niveau {level}`
	elseif id == "guetteurs" then
		return `-{math.round(level * Config.LOOKOUT * 100)} % de suspicion`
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
