package com.bloomcare;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.Executors;

/**
 * Main entry point for BloomCare Postpartum Recovery & Care Server.
 */
public final class Main {

    public static void main(String[] args) throws IOException {
        int port = resolvePort(args);
        Path baseDir = Paths.get("").toAbsolutePath();
        Path dataDir = baseDir.resolve("data");
        Path webDir = baseDir.resolve("web");

        DataStore store = new DataStore(dataDir);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", new ApiHandler(store, webDir));
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        int boundPort = server.getAddress().getPort();
        System.out.println("BloomCare Postpartum Tracker running at http://127.0.0.1:" + boundPort);
        System.out.println("Login / Signup available at http://127.0.0.1:" + boundPort + "/login");
    }

    private static int resolvePort(String[] args) {
        if (args.length > 0) {
            try {
                return Integer.parseInt(args[0]);
            } catch (NumberFormatException ignored) {
            }
        }
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            try {
                return Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return 8080;
    }
}
