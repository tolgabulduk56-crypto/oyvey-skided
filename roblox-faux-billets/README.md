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
- Achète du matériel sur l'ordinateur ou devant chaque machine.
- 8 billets différents selon le réalisme (0 à 100 %).
- Ta base évolue : garage, maison, entrepôt, base secrète. Chacune débloque du matériel.
- Chaque billet use 1 feuille et 1 dose d'encre : commande-les (ordinateur > Stock).
- Tout est livré devant ta base : récupère le colis, puis installe la machine.
- Les imprimantes en plus se posent où tu veux ; touche R près d'une machine pour la déplacer.
- Dès l'entrepôt : imprimeurs, magasinier et guetteurs, payés chaque minute (sinon grève).
- Graphismes : ombres, ciel, reflets, vitres et réverbères allumés la nuit. Bouton « beaux / rapides » sur l'ordinateur ; le jeu s'allège tout seul sous 28 images par seconde.
- L'ordinateur de ta base (touche C) sert à tout acheter, voir ton billet, tes missions et tes cadeaux.
- Véhicules : trottinette (400 $), moto (maison), voiture de sport (entrepôt). Touche V ou bouton pour rouler, sauf pendant une descente.
- Carte (touche M) : clients, base, contrat, police. Touche la carte pour poser un repère que la flèche suit.
- Commerces (ordinateur > Équipe) : lavage auto, pizzeria, marché fermier et hôtel du lac. Leur caisse se remplit en 12 minutes, à relever sur place.
- Magasins de l'avenue (supérette, mode, électro) : paie avec tes faux billets. Le vendeur contrôle à l'œil, au stylo, à la lampe UV ou à la machine ;
  appuie sur DISTRAIRE (touche R) dans la zone verte. Repéré : billets perdus, +40 de suspicion et 60 s dehors.
- Fontaine : lance des billets pour devenir populaire (jusqu'à +30 % à la vente). La foule grossit tant que tu restes ; à 100 %, la police arrive.
- 12 lingots cachés dans la vallée : chacun donne +2 % de valeur pour toujours.
- Course « Grand tour » (arche à l'est de la ville) : médailles or, argent et bronze, récompense toutes les 5 minutes.
- Météo : sous la pluie, la suspicion monte 20 % moins vite ; il neige près des montagnes.
- La nuit, les ventes attirent 30 % de suspicion en moins.
- Cinq cadeaux par jour selon ton temps de jeu, et des succès à réclamer sur l'ordinateur.
- Chaque changement d'identité donne un point de talent, gardé pour toujours.
- Une mallette perdue tombe en ville toutes les 2 minutes : suis le rayon doré.
- La peinture de ta base se change gratuitement sur l'ordinateur.
- Chaque nouveau lieu coûte cher : maison 50 000 $, entrepôt 5 millions, base secrète 250 millions.
- Difficulté : la presse tombe en panne (touche Q ou bouton orange pour appeler un réparateur, payant), un client se lasse si tu lui vends
  trop souvent, et chaque descente ajoute une étoile de recherche (suspicion et amende plus fortes).
- Après chaque changement d'identité, le matériel coûte plus cher. Neuf rangs, jusqu'à Légende (30 identités).
- Téléphone (bouton OFFRES ou touche T) : des contrebandiers proposent des contrats. Accepte,
  négocie une fois ou refuse, puis livre au point de rendez-vous. Attention aux contacts louches.
- Lumière bleue (bouton 🔦 ou touche G) : montre les marques cachées du billet.
- 3 missions en permanence, billets en or (x10), client à l'heure de pointe (x2).
- Cadeau du jour, gains pendant l'absence (4 h max), tableau des plus riches.
- La ville a 2 rues résidentielles, une avenue commerçante, des voitures et des passants.
- Autour : une vallée de 1 400 studs fermée par des montagnes enneigées, avec un lac, une rivière et son pont, un vieux village, un lotissement en cercle, une ferme, des forêts et une route en boucle. Les rendez-vous hors de la ville paient 30 à 40 % de plus.
- Trop de suspicion fait venir la police : rentre à ta base ou paie 15 % d'amende.
- À 100 %, change d'identité à l'aéroport : tu recommences avec un bonus permanent.

## Gamepass et produits

1. Publie le jeu, puis sur create.roblox.com ouvre ton jeu > Monetization.
2. Crée les 7 gamepass et les 3 produits (liste dans `Config.Passes` et `Config.Products`).
3. Dans Studio, ouvre ReplicatedStorage > Shared > Config et remplace chaque `id = 0`
   par le numéro du pass ou du produit. Publie à nouveau.

Tant que l'id vaut 0, le bouton affiche « Bientôt ». Dans Studio il affiche « Tester »
et donne le pass gratuitement pour essayer.

## Codes promo

Ils sont dans ServerScriptService > Codes (`src/server/Codes.luau`), invisibles pour les joueurs :
BIENVENUE, BLOXIE, ENTREPOT. Ajoute les tiens en majuscules ; chacun sert une fois par joueur.

## Modifier

Prix, vitesses, clients et police sont dans `src/shared/Config.luau`. Dans Studio :
ReplicatedStorage > Shared > Config.

Avec [Lune](https://github.com/lune-org/lune) :

    lune run tools/build   # recrée FauxBillets.rbxl
    lune run tools/test    # joue une partie simulée et vérifie les règles
