package com.library.server.net;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class SessionRegistry {
    private final CopyOnWriteArrayList<ClientHandler> handlers = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<String, ClientHandler> sessions = new ConcurrentHashMap<>();

    public void register(ClientHandler handler) {
        if (handler != null) {
            handlers.addIfAbsent(handler);
        }
    }

    public void unregister(ClientHandler handler) {
        if (handler == null) {
            return;
        }
        handlers.remove(handler);
        String username = handler.getUsername();
        if (username != null) {
            sessions.remove(username, handler);
        }
    }

    public void login(String username, ClientHandler handler) {
        if (username == null || handler == null) {
            return;
        }
        register(handler);
        sessions.put(username, handler);
    }

    public void logout(ClientHandler handler) {
        if (handler == null) {
            return;
        }
        String username = handler.getUsername();
        if (username != null) {
            sessions.remove(username, handler);
        }
    }

    public ClientHandler getHandler(String username) {
        return username == null ? null : sessions.get(username);
    }

    public List<ClientHandler> getHandlers() {
        return List.copyOf(handlers);
    }

    public List<String> getAddresses() {
        return handlers.stream().map(ClientHandler::getClientAddress).toList();
    }

    public int size() {
        return handlers.size();
    }

    public Map<String, ClientHandler> getSessions() {
        return Map.copyOf(sessions);
    }
}
