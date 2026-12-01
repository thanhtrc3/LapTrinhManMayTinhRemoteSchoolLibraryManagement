package com.library.server.net;

import com.library.common.net.EventPublisher;
import com.library.common.net.EventType;
import com.library.common.net.MulticastMessage;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.ServerStats;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class LibraryServer implements EventPublisher, AutoCloseable {
    public static final int DEFAULT_TCP_PORT = 8888;
    public static final int THREAD_POOL_SIZE = 50;
    public static final int MAX_CLIENT_THREADS = 200;

    private final ServerSocket serverSocket;
    private final LibraryService service;
    private final SessionRegistry registry = new SessionRegistry();
    private final ServerStatsTracker stats = new ServerStatsTracker();
    // Dùng ThreadPoolExecutor co giãn (core=50, max=200) với SynchronousQueue để client thứ 51..200 không bị treo hàng đợi,
    // đồng thời vẫn chặn cứng ở mức 200 kết nối đồng thời tránh tràn RAM.
    private final ExecutorService clientPool = new ThreadPoolExecutor(
            THREAD_POOL_SIZE,
            MAX_CLIENT_THREADS,
            60L, TimeUnit.SECONDS,
            new SynchronousQueue<>(),
            task -> {
                Thread thread = new Thread(task, "library-client-worker");
                thread.setDaemon(true);
                return thread;
            }
    );
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, task -> {
        Thread thread = new Thread(task, "library-scheduler");
        thread.setDaemon(true);
        return thread;
    });
    private final UdpDiscoveryServer discoveryServer;
    private final MulticastAnnouncementService multicastService;
    private final Thread acceptThread;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public LibraryServer() throws IOException {
        this(DEFAULT_TCP_PORT);
    }

    public LibraryServer(int tcpPort) throws IOException {
        this(tcpPort, new DataStorage(Paths.get("data")));
    }

    public LibraryServer(int tcpPort, DataStorage storage) throws IOException {
        this(tcpPort, new LibraryService(storage));
    }

    public LibraryServer(int tcpPort, LibraryService service) throws IOException {
        this(tcpPort, service, UdpDiscoveryServer.DEFAULT_PORT, tcpPort,
                null, MulticastAnnouncementService.DEFAULT_GROUP, MulticastAnnouncementService.DEFAULT_PORT);
    }

    public LibraryServer(int tcpPort, LibraryService service, int udpPort, String advertisedAddress,
                         String multicastGroup, int multicastPort) throws IOException {
        this(tcpPort, service, udpPort, tcpPort, advertisedAddress, multicastGroup, multicastPort);
    }

    public LibraryServer(int tcpPort, LibraryService service, int udpPort, int advertisedTcpPort,
                         String advertisedAddress, String multicastGroup, int multicastPort) throws IOException {
        this.service = service;
        this.service.setPublisher(this);
        this.serverSocket = new ServerSocket();
        this.serverSocket.setReuseAddress(true);
        this.serverSocket.bind(new InetSocketAddress(tcpPort));
        int effectiveAdvertisedPort = advertisedTcpPort > 0 ? advertisedTcpPort : getTcpPort();
        this.discoveryServer = new UdpDiscoveryServer(udpPort, effectiveAdvertisedPort, advertisedAddress);
        this.multicastService = new MulticastAnnouncementService(multicastGroup, multicastPort, "LibraryServer");
        this.acceptThread = new Thread(this::acceptLoop, "tcp-accept-" + getTcpPort());
    }

    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        discoveryServer.start();
        scheduleTasks();
        acceptThread.start();
        System.out.println("[A2] TCP server listening on " + getTcpPort()
                + " with thread pool " + THREAD_POOL_SIZE + ".." + MAX_CLIENT_THREADS);
    }

    public void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        try {
            serverSocket.close();
        } catch (IOException e) {
            System.out.println("[A2] đóng server socket: " + e.getMessage());
        }
        for (ClientHandler handler : registry.getHandlers()) {
            handler.close();
        }
        try {
            acceptThread.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        clientPool.shutdownNow();
        scheduler.shutdownNow();
        try {
            scheduler.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        discoveryServer.stop();
        multicastService.stop();
        System.out.println("[A2] server stopped");
    }

    public int getTcpPort() {
        return serverSocket.getLocalPort();
    }

    public int getUdpPort() {
        return discoveryServer.getLocalPort();
    }

    public LibraryService getService() {
        return service;
    }

    public SessionRegistry getRegistry() {
        return registry;
    }

    public ServerStatsTracker getStats() {
        return stats;
    }

    public UdpDiscoveryServer getDiscoveryServer() {
        return discoveryServer;
    }

    public MulticastAnnouncementService getMulticastService() {
        return multicastService;
    }

    public boolean isRunning() {
        return running.get();
    }

    public ServerStats createStats() {
        return new ServerStats(registry.size(), registry.getAddresses(),
                stats.getAveragePingMs(), stats.getTotalBytesSent());
    }

    public void addBytesSent(long bytes) {
        stats.addBytesSent(bytes);
    }

    public void recordPingSample(long millis) {
        stats.recordPing(millis);
    }

    public void onHandlerDisconnected(ClientHandler handler) {
        if (handler == null) {
            return;
        }
        registry.unregister(handler);
        System.out.println("[A12] cleanup connection " + handler.getClientAddress());
    }

    public void announce(String title, String content) throws IOException {
        MulticastMessage message = new MulticastMessage(title, content, System.currentTimeMillis(), "LibraryServer");
        multicastService.send(message);
        publish(new RealtimeEvent(EventType.ANNOUNCEMENT, null, title + " — " + content, message));
    }

    @Override
    public void publish(RealtimeEvent event) {
        if (event == null) {
            return;
        }
        if (event.getTargetUsername() == null) {
            for (ClientHandler handler : registry.getHandlers()) {
                handler.sendEvent(event);
            }
        } else {
            ClientHandler target = registry.getHandler(event.getTargetUsername());
            if (target != null) {
                target.sendEvent(event);
            }
        }
    }

    public void runCheckOverdue() {
        service.checkOverdue();
    }

    public void runExpireReservations() {
        service.expireReservations();
    }

    public static long millisUntilNextMidnight() {
        LocalDateTime now = LocalDateTime.now();
        return Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis();
    }

    private void scheduleTasks() {
        scheduler.scheduleWithFixedDelay(this::safeExpireReservations, 1, 1, TimeUnit.MINUTES);
        scheduler.scheduleWithFixedDelay(this::safeCheckOverdue, 1, 1, TimeUnit.MINUTES);
        scheduler.scheduleAtFixedRate(this::safeCheckOverdue, millisUntilNextMidnight(),
                TimeUnit.DAYS.toMillis(1), TimeUnit.MILLISECONDS);
        System.out.println("[A8] scheduler started: expireReservations/checkOverdue every 1m, overdue at 00:00 (in "
                + millisUntilNextMidnight() + "ms)");
    }

    private void safeExpireReservations() {
        try {
            runExpireReservations();
        } catch (Exception e) {
            System.out.println("[A8] expireReservations error: " + e.getMessage());
        }
    }

    private void safeCheckOverdue() {
        try {
            runCheckOverdue();
        } catch (Exception e) {
            System.out.println("[A8] checkOverdue error: " + e.getMessage());
        }
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket socket = serverSocket.accept();
                try {
                    clientPool.execute(new ClientHandler(socket, this, service, registry));
                } catch (RejectedExecutionException e) {
                    socket.close();
                    System.out.println("[A2] thread pool đầy, từ chối kết nối mới");
                }
            } catch (IOException e) {
                if (running.get()) {
                    System.out.println("[A2] accept error: " + e.getMessage());
                }
            }
        }
    }

    @Override
    public void close() {
        stop();
    }
}
