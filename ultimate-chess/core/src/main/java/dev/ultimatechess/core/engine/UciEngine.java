package dev.ultimatechess.core.engine;

import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Drives an external engine such as Stockfish through the UCI protocol. The engine is a separate
 * program that only communicates over its standard input and output.
 */
public final class UciEngine implements ChessEngine {
    private static final String EOF = "\u0000eof";
    private static final int MAX_LINES = 10;

    private final Process process;
    private final BufferedWriter in;
    private final BlockingQueue<String> output = new LinkedBlockingQueue<>();
    private final Set<String> options = new HashSet<>();
    private final Object writeLock = new Object();
    private String name = "UCI engine";
    private int multiPv = 1;
    private volatile boolean closed;
    private volatile boolean searching;

    /** Starts the executable and performs the UCI handshake. */
    public UciEngine(Path executable, int threads, int hashMegabytes) {
        try {
            ProcessBuilder builder = new ProcessBuilder(executable.toAbsolutePath().toString());
            if (executable.toAbsolutePath().getParent() != null) {
                builder.directory(executable.toAbsolutePath().getParent().toFile());
            }
            builder.redirectErrorStream(true);
            process = builder.start();
        } catch (IOException e) {
            throw new EngineException("Could not start " + executable.getFileName() + ": " + e.getMessage(), e);
        }
        in = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        Thread reader = new Thread(this::pump, "Chess engine output");
        reader.setDaemon(true);
        reader.start();
        try {
            send("uci");
            for (String line = read(10_000); !line.equals("uciok"); line = read(10_000)) {
                if (line.startsWith("id name ")) {
                    name = line.substring(8).trim();
                } else if (line.startsWith("option name ")) {
                    int type = line.indexOf(" type ");
                    options.add(line.substring(12, type < 0 ? line.length() : type).trim());
                }
            }
            setOption("Threads", String.valueOf(Math.max(1, threads)));
            setOption("Hash", String.valueOf(Math.max(1, hashMegabytes)));
            sync(10_000);
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    private void pump() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                output.add(line);
            }
        } catch (IOException ignored) {
            // the process was closed
        }
        output.add(EOF);
    }

    private void send(String command) {
        synchronized (writeLock) {
            try {
                in.write(command);
                in.write('\n');
                in.flush();
            } catch (IOException e) {
                throw new EngineException("The engine stopped responding.", e);
            }
        }
    }

    private String read(long timeoutMillis) {
        try {
            String line = output.poll(timeoutMillis, TimeUnit.MILLISECONDS);
            if (line == null) {
                throw new EngineException("The engine did not answer in time.");
            }
            if (line.equals(EOF)) {
                output.add(EOF);
                throw new EngineException("The engine exited unexpectedly.");
            }
            return line;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EngineException("Interrupted while waiting for the engine.", e);
        }
    }

    private void sync(long timeoutMillis) {
        send("isready");
        while (!read(timeoutMillis).equals("readyok")) {
            // skip anything still in the pipe
        }
    }

    public boolean supports(String option) {
        return options.contains(option);
    }

    /** Sets an option if the engine knows it. Must not be called during a search. */
    public synchronized void setOption(String option, String value) {
        if (options.contains(option)) {
            send("setoption name " + option + " value " + value);
        }
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public synchronized void newGame() {
        send("ucinewgame");
        sync(10_000);
    }

    @Override
    public boolean isUsable() {
        return !closed && process.isAlive();
    }

    @Override
    public void stop() {
        if (searching && !closed) {
            try {
                send("stop");
            } catch (EngineException ignored) {
                // search() reports the failure
            }
        }
    }

    @Override
    public synchronized SearchResult search(SearchRequest request, Consumer<SearchResult> progress) {
        Position root = request.position();
        if (!root.hasLegalMoves()) {
            return new SearchResult(List.of(), 0, 0);
        }
        int wanted = Math.min(MAX_LINES, request.multiPv());
        if (wanted != multiPv) {
            setOption("MultiPV", String.valueOf(wanted));
            multiPv = wanted;
        }
        StringBuilder position = new StringBuilder("position fen ").append(request.startFen());
        if (!request.moves().isEmpty()) {
            position.append(" moves");
            for (int m : request.moves()) {
                position.append(' ').append(Move.uci(m));
            }
        }
        send(position.toString());
        StringBuilder go = new StringBuilder("go");
        if (request.depth() > 0) {
            go.append(" depth ").append(request.depth());
        }
        if (request.timeMillis() > 0) {
            go.append(" movetime ").append(request.timeMillis());
        }
        if (request.nodes() > 0) {
            go.append(" nodes ").append(request.nodes());
        }
        searching = true;
        send(go.toString());

        SearchResult.Line[] lines = new SearchResult.Line[MAX_LINES];
        long nodes = 0;
        int depth = 0;
        long hardLimit = request.timeMillis() > 0 ? request.timeMillis() + 15_000 : 180_000;
        long deadline = System.currentTimeMillis() + hardLimit;
        try {
            while (true) {
                String line;
                try {
                    line = read(Math.max(1, deadline - System.currentTimeMillis()));
                } catch (EngineException e) {
                    if (Thread.interrupted()) {
                        // Leave the engine in a clean state, then let the caller see the interruption.
                        send("stop");
                        while (!read(5_000).startsWith("bestmove")) {
                            // drain
                        }
                        Thread.currentThread().interrupt();
                        return assemble(lines, depth, nodes, root, null);
                    }
                    close();
                    throw e;
                }
                if (line.startsWith("bestmove")) {
                    String[] parts = line.split("\\s+");
                    return assemble(lines, depth, nodes, root, parts.length > 1 ? parts[1] : null);
                }
                if (!line.startsWith("info ") || !line.contains(" pv ") || !line.contains(" score ")
                        || line.contains(" lowerbound") || line.contains(" upperbound")) {
                    continue;
                }
                Info info = Info.parse(line, root);
                if (info == null || info.rank < 1 || info.rank > MAX_LINES) {
                    continue;
                }
                lines[info.rank - 1] = new SearchResult.Line(info.score, info.moves, info.depth);
                depth = Math.max(depth, info.depth);
                nodes = Math.max(nodes, info.nodes);
                if (progress != null && info.rank == Math.min(wanted, root.legalMoves().length)) {
                    progress.accept(assemble(lines, depth, nodes, root, null));
                }
            }
        } finally {
            searching = false;
        }
    }

    private static SearchResult assemble(SearchResult.Line[] lines, int depth, long nodes, Position root, String best) {
        List<SearchResult.Line> out = new ArrayList<>();
        for (SearchResult.Line l : lines) {
            if (l != null) {
                out.add(l);
            }
        }
        if (out.isEmpty()) {
            int move = best == null ? Move.NONE : root.parseUci(best);
            out.add(new SearchResult.Line(Score.EQUAL, List.of(move != Move.NONE ? move : root.legalMoves()[0]), 0));
        }
        return new SearchResult(List.copyOf(out), depth, nodes);
    }

    private record Info(int rank, int depth, long nodes, Score score, List<Integer> moves) {
        static Info parse(String line, Position root) {
            String[] t = line.split("\\s+");
            int rank = 1;
            int depth = 0;
            long nodes = 0;
            Score score = null;
            List<Integer> moves = new ArrayList<>();
            try {
                for (int i = 1; i < t.length; i++) {
                    switch (t[i]) {
                        case "multipv" -> rank = Integer.parseInt(t[++i]);
                        case "depth" -> depth = Integer.parseInt(t[++i]);
                        case "nodes" -> nodes = Long.parseLong(t[++i]);
                        case "score" -> {
                            String kind = t[++i];
                            int value = Integer.parseInt(t[++i]);
                            score = kind.equals("mate") ? Score.mate(value) : Score.cp(value);
                        }
                        case "pv" -> {
                            Position p = root.copy();
                            for (i++; i < t.length; i++) {
                                int m = p.parseUci(t[i]);
                                if (m == Move.NONE) {
                                    break;
                                }
                                moves.add(m);
                                p.make(m);
                            }
                        }
                        default -> {
                        }
                    }
                }
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                return null;
            }
            return score == null || moves.isEmpty() ? null : new Info(rank, depth, nodes, score, List.copyOf(moves));
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            synchronized (writeLock) {
                in.write("stop\nquit\n");
                in.flush();
            }
        } catch (IOException ignored) {
            // already gone
        }
        process.onExit().orTimeout(1500, TimeUnit.MILLISECONDS).whenComplete((p, e) -> process.destroyForcibly());
    }
}
