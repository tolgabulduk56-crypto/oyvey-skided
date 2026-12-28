--!strict
-- Codes promo. Ce module reste côté serveur : les joueurs ne peuvent pas lire la liste.
-- cargos = argent, en nombre de sacs pleins ; packs = paquets de feuilles et d'encre.
-- Chaque joueur peut utiliser un code une seule fois. Écris les codes en MAJUSCULES.
local Codes: { [string]: { cargos: number, packs: number } } = {
	BIENVENUE = { cargos = 2, packs = 1 },
	BLOXIE = { cargos = 4, packs = 0 },
	ENTREPOT = { cargos = 3, packs = 2 },
}
return Codes
