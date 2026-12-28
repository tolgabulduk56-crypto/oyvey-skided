# Faux Billets Tycoon

Jeu Roblox : tu commences avec des billets gribouillés au feutre et tu améliores ton
base jusqu'au billet « indétectable ». Monnaie et pays imaginaires.

## Lancer

1. Ouvre `FauxBillets.rbxl` dans Roblox Studio.
2. Appuie sur Play (F5).
3. Pour publier : File > Publish to Roblox, puis dans les réglages du jeu mets
   **6 joueurs maximum** (il y a 6 bases).
4. Pour tester la sauvegarde dans Studio : Game Settings > Security >
   Enable Studio Access to API Services (le jeu doit être publié).

## Jouer

- La presse imprime toute seule ; marche près de la caisse pour remplir ton sac.
- Vends ton sac en ville, sur l'avenue. 5 clients : plus ils paient, plus ils sont exigeants.
- Achète du matériel à l'atelier (touche F) ou devant chaque machine.
- 8 billets différents selon le réalisme (0 à 100 %).
- Ta base évolue : garage, maison, entrepôt, base secrète. Chacune débloque du matériel.
- Téléphone (bouton OFFRES ou touche T) : des contrebandiers proposent des contrats. Accepte,
  négocie une fois ou refuse, puis livre au point de rendez-vous. Attention aux contacts louches.
- Lumière bleue (bouton 🔦 ou touche G) : montre les marques cachées du billet.
- 3 missions en permanence, billets en or (x10), client à l'heure de pointe (x2).
- Cadeau du jour, gains du livreur pendant l'absence (4 h max), tableau des plus riches.
- La ville a 2 rues résidentielles, une avenue commerçante, des voitures et des passants.
- Trop de suspicion fait venir la police : rentre à ta base ou paie 15 % d'amende.
- À 100 %, change d'identité à l'aéroport : tu recommences avec un bonus permanent.

## Modifier

Prix, vitesses, clients et police sont dans `src/shared/Config.luau`. Dans Studio :
ReplicatedStorage > Shared > Config.

Avec [Lune](https://github.com/lune-org/lune) :

    lune run tools/build   # recrée FauxBillets.rbxl
    lune run tools/test    # joue une partie simulée et vérifie les règles
