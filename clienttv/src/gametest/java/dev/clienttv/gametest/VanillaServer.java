package dev.clienttv.gametest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The official server, in its own process and without any mod. */
final class VanillaServer implements AutoCloseable {
	static final int PORT = 25599;

	private final Process process;
	private final PrintWriter console;
	private final StringBuffer log = new StringBuffer();

	VanillaServer(Path jar, Path directory) throws IOException, InterruptedException {
		if (!"true".equals(System.getenv("CLIENTTV_TEST_EULA"))) {
			throw new IllegalStateException("The official server needs your agreement: read https://aka.ms/MinecraftEULA, then set CLIENTTV_TEST_EULA=true");
		}
		Files.createDirectories(directory);
		Files.writeString(directory.resolve("eula.txt"), "eula=true\n");
		Files.writeString(directory.resolve("server.properties"), """
				online-mode=false
				server-ip=127.0.0.1
				server-port=%d
				level-type=minecraft\\:flat
				generate-structures=false
				gamemode=creative
				difficulty=peaceful
				spawn-protection=0
				view-distance=8
				""".formatted(PORT));
		process = new ProcessBuilder(ProcessHandle.current().info().command().orElse("java"), "-Xmx1G", "-jar", jar.toAbsolutePath().toString(), "nogui")
				.directory(directory.toFile()).redirectErrorStream(true).start();
		// The game may stop without closing the checks properly.
		Runtime.getRuntime().addShutdownHook(new Thread(process::destroyForcibly));
		console = new PrintWriter(process.getOutputStream(), true, StandardCharsets.UTF_8);
		CountDownLatch started = new CountDownLatch(1);
		Thread reader = new Thread(() -> {
			try (BufferedReader lines = process.inputReader()) {
				for (String line; (line = lines.readLine()) != null;) {
					log.append(line).append('\n');
					if (line.contains("Done (")) started.countDown();
				}
			} catch (IOException ignored) {
				// The server stopped.
			}
		}, "Vanilla server log");
		reader.setDaemon(true);
		reader.start();
		if (!started.await(90, TimeUnit.SECONDS)) throw new IOException("The server did not start:\n" + log);
	}

	void run(String command) {
		console.println(command);
	}

	String log() {
		return log.toString();
	}

	@Override
	public void close() {
		run("stop");
		try {
			if (!process.waitFor(20, TimeUnit.SECONDS)) process.destroyForcibly();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			process.destroyForcibly();
		}
	}
}
