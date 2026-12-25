package dev.ultimatechess.client;

import dev.ultimatechess.client.gfx.PieceArt;
import dev.ultimatechess.client.model.PieceStyle;
import dev.ultimatechess.core.analysis.GameAnalyzer;
import dev.ultimatechess.core.bots.Champion;
import dev.ultimatechess.core.bots.Difficulty;
import dev.ultimatechess.core.coach.CoachLevel;

/** Everything the player can configure; saved as {@code settings.json}. */
public final class Settings {
    // Diagrams
    public BoardTheme theme = BoardTheme.WALNUT;
    public PieceArt pieceArt = PieceArt.CLASSIC;
    public boolean coordinates = true;
    public boolean legalMoves = true;
    public boolean highlightLast = true;
    public float animationMillis = 180;

    // Boards in the world
    public WoodType wood = WoodType.WALNUT;
    public PieceStyle pieceStyle = PieceStyle.STAUNTON;
    public PieceStyle electricStyle = PieceStyle.MODERN;
    public String whiteColor = "#F0DDB6";
    public String blackColor = "#4A3024";
    public String glowColor = "#38D6FF";
    public float lighting = 0.35f;
    public int renderDistance = 128;
    public boolean enhancedVisibility;
    public boolean worldCoordinates = true;
    public boolean panels = true;
    public boolean sitDown = true;
    public boolean particles = true;
    public float boardSize = 2;

    // Sounds
    public float volume = 0.8f;
    public boolean moveSounds = true;
    public boolean interfaceSounds = true;
    public boolean clockWarning = true;

    // Playing
    public boolean autoQueen;
    public boolean confirmResign = true;
    public boolean flipLocalBoard;
    public boolean showEvaluation = true;

    public String champion = Champion.CARLSEN.id();
    public Difficulty difficulty = Difficulty.CASUAL;

    // Analysis and coach
    public boolean autoReview = true;
    public GameAnalyzer.Quality quality = GameAnalyzer.Quality.STANDARD;
    public CoachLevel coachLevel = CoachLevel.INTERMEDIATE;
    public boolean liveCoach = true;
    public boolean nativeEngine = true;
    public String enginePath = "";
    public int engineThreads = 1;
    public int engineHash = 64;

    // Online
    public String server = "";
    public boolean guest;
    public boolean autoConnect;
    public boolean shareBoards = true;
    public boolean directLink = true;
    public int hostPort = 27960;

    // Chess.com and imported games
    public String chessComUser = "";
    public boolean chessComSync;
    public String importName = "";

    /** Repairs values from edited or older files, where unknown names become null. */
    void validate() {
        Settings d = new Settings();
        theme = theme == null ? d.theme : theme;
        pieceArt = pieceArt == null ? d.pieceArt : pieceArt;
        wood = wood == null ? d.wood : wood;
        pieceStyle = pieceStyle == null ? d.pieceStyle : pieceStyle;
        electricStyle = electricStyle == null ? d.electricStyle : electricStyle;
        quality = quality == null ? d.quality : quality;
        coachLevel = coachLevel == null ? d.coachLevel : coachLevel;
        difficulty = difficulty == null ? d.difficulty : difficulty;
        whiteColor = whiteColor == null ? d.whiteColor : whiteColor;
        blackColor = blackColor == null ? d.blackColor : blackColor;
        glowColor = glowColor == null ? d.glowColor : glowColor;
        enginePath = enginePath == null ? "" : enginePath;
        server = server == null ? "" : server;
        chessComUser = chessComUser == null ? "" : chessComUser;
        importName = importName == null ? "" : importName;
        animationMillis = clamp(animationMillis, 0, 600);
        lighting = clamp(lighting, 0, 1);
        volume = clamp(volume, 0, 1);
        boardSize = clamp(boardSize, 1, 8);
        renderDistance = Math.round(clamp(renderDistance, 32, 256));
        engineThreads = Math.round(clamp(engineThreads, 1, Math.max(1, Runtime.getRuntime().availableProcessors() - 1)));
        engineHash = Math.round(clamp(engineHash, 16, 1024));
        hostPort = hostPort < 1024 || hostPort > 65535 ? d.hostPort : hostPort;
    }

    /** The opponent chosen last. */
    public Champion champion() {
        Champion c = Champion.byId(champion);
        return c == null ? Champion.CARLSEN : c;
    }

    private static float clamp(float v, float min, float max) {
        return Float.isNaN(v) ? min : Math.max(min, Math.min(max, v));
    }

    /** Colors of two-dimensional boards. */
    public enum BoardTheme {
        WALNUT("Walnut", 0xFFEBD3AE, 0xFFAE7D55), MAPLE("Maple", 0xFFF2E0BE, 0xFFCB9A62), FOREST("Forest", 0xFFEDEED6, 0xFF769455),
        OCEAN("Ocean", 0xFFDEE5EC, 0xFF7C9BB5), SLATE("Slate", 0xFFD6D9DE, 0xFF7F8794), ROSE("Rose", 0xFFF3E3E0, 0xFFC08A86),
        LAVENDER("Lavender", 0xFFE9E3F1, 0xFF9583B4), MIDNIGHT("Midnight", 0xFF8C97AE, 0xFF4C566F), NEON("Neon", 0xFF22384A, 0xFF101C28);

        public final String title;
        public final int light;
        public final int dark;

        BoardTheme(String title, int light, int dark) {
            this.title = title;
            this.light = light;
            this.dark = dark;
        }
    }

    /** Woods and stones of the wooden board: two square colors, a frame color and grain patterns. */
    public enum WoodType {
        WALNUT("Walnut & Maple", 0xFFE6C796, 0xFF7A4B2E, 0xFF55311E, 1, 2), OAK("Oak", 0xFFE8CFA0, 0xFFA8743F, 0xFF7F5429, 1, 2),
        MAHOGANY("Mahogany", 0xFFEBC9A2, 0xFF8A3B2A, 0xFF62261B, 1, 2), EBONY("Ebony & Boxwood", 0xFFEFD9A7, 0xFF3A2C27, 0xFF29201D, 1, 3),
        BIRCH("Birch & Cherry", 0xFFF1E3C6, 0xFFB5714A, 0xFFC9A67C, 1, 2), ROSEWOOD("Rosewood", 0xFFE2B98B, 0xFF6B2F31, 0xFF4B2024, 1, 3),
        MARBLE("Marble", 0xFFEDEBE6, 0xFF5E6B66, 0xFF3F4644, 4, 4), GREEN("Tournament", 0xFFEDEBD3, 0xFF5F8F5A, 0xFF5B3A23, 1, 1);

        public final String title;
        public final int light;
        public final int dark;
        public final int frame;
        public final int lightTile;
        public final int darkTile;

        WoodType(String title, int light, int dark, int frame, int lightTile, int darkTile) {
            this.title = title;
            this.light = light;
            this.dark = dark;
            this.frame = frame;
            this.lightTile = lightTile;
            this.darkTile = darkTile;
        }
    }
}
