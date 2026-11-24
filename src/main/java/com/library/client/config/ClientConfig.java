package com.library.client.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Đọc/ghi cấu hình kết nối server (config.properties: server.ip, server.port).
 * Để trống hoặc giá trị không hợp lệ sẽ tự động quay về mặc định 127.0.0.1:8888.
 */
public class ClientConfig {
    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 8888;
    private static final String KEY_HOST = "server.ip";
    private static final String KEY_PORT = "server.port";

    private final Path configFile;
    private String host = DEFAULT_HOST;
    private int port = DEFAULT_PORT;

    public ClientConfig() {
        this(Path.of("config.properties"));
    }

    public ClientConfig(Path configFile) {
        this.configFile = configFile;
        load();
    }

    public static String resolveHost(String input) {
        if (input == null || input.trim().isEmpty()) {
            return DEFAULT_HOST;
        }
        return input.trim();
    }

    public static int resolvePort(String input) {
        if (input == null || input.trim().isEmpty()) {
            return DEFAULT_PORT;
        }
        try {
            int parsed = Integer.parseInt(input.trim());
            if (parsed >= 1 && parsed <= 65535) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
        }
        return DEFAULT_PORT;
    }

    public void load() {
        if (!Files.exists(configFile)) {
            this.host = DEFAULT_HOST;
            this.port = DEFAULT_PORT;
            return;
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(configFile, StandardCharsets.UTF_8)) {
            props.load(reader);
            this.host = resolveHost(props.getProperty(KEY_HOST));
            this.port = resolvePort(props.getProperty(KEY_PORT));
        } catch (IOException e) {
            this.host = DEFAULT_HOST;
            this.port = DEFAULT_PORT;
        }
    }

    public void save(String hostInput, String portInput) throws IOException {
        this.host = resolveHost(hostInput);
        this.port = resolvePort(portInput);
        save();
    }

    public void save() throws IOException {
        Path parent = configFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties props = new Properties();
        props.setProperty(KEY_HOST, host);
        props.setProperty(KEY_PORT, String.valueOf(port));
        try (Writer writer = Files.newBufferedWriter(configFile, StandardCharsets.UTF_8)) {
            props.store(writer, "Remote School Library Client Config");
        }
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = resolveHost(host);
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = (port >= 1 && port <= 65535) ? port : DEFAULT_PORT;
    }
}
