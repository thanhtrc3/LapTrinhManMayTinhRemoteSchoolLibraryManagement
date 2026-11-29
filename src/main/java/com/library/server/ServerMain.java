package com.library.server;

import com.library.server.net.LibraryServer;

public final class ServerMain {
    private ServerMain() {
    }

    public static void main(String[] args) {
        try {
            int port = args.length > 0 ? Integer.parseInt(args[0]) : LibraryServer.DEFAULT_TCP_PORT;
            LibraryServer server = new LibraryServer(port);
            Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "server-shutdown"));
            server.start();
        } catch (Exception e) {
            System.out.println("[FATAL] Không thể khởi động server: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
