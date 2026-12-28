# Faux Billets Tycoon

Jeu Roblox : tu commences avec des billets gribouillés au feutre et tu améliores ton
entrepôt jusqu'au billet « indétectable ». Monnaie et pays imaginaires.

## Lancer

1. Ouvre `FauxBillets.rbxl` dans Roblox Studio.
2. Appuie sur Play (F5).
3. Pour publier : File > Publish to Roblox, puis dans les réglages du jeu mets
   **6 joueurs maximum** (il y a 6 entrepôts).
4. Pour tester la sauvegarde dans Studio : Game Settings > Security >
   Enable Studio Access to API Services (le jeu doit être publié).

## Jouer

- La presse imprime toute seule ; marche près de la caisse pour remplir ton sac.
- Vends ton sac sur la place. 5 clients : plus ils paient, plus ils sont exigeants.
- Achète du matériel à l'atelier (touche F) ou devant chaque machine.
- 8 billets différents selon le réalisme (0 à 100 %).
- Trop de suspicion fait venir la police : rentre à l'entrepôt ou paie 15 % d'amende.
- À 100 %, change d'identité à l'aéroport : tu recommences avec un bonus permanent.

## Modifier

Prix, vitesses, clients et police sont dans `src/shared/Config.luau`. Dans Studio :
ReplicatedStorage > Shared > Config.

Avec [Lune](https://github.com/lune-org/lune) :

    lune run tools/build   # recrée FauxBillets.rbxl
    lune run tools/test    # joue une partie simulée et vérifie les règles
