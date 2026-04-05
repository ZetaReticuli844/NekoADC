package com.nekolb.lbv.Proxy;


import com.nekolb.lbv.Model.VirtualServer;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ProxyEngine — the core of the ADC.
 *
 * Responsibilities:
 *   - Bind a ServerSocket to each VirtualServer's VIP:port
 *   - Run an accept loop per VirtualServer in the background
 *   - On each accepted connection, pick a backend using LbAlgorithm
 *       ROUND_ROBIN    → pickRoundRobin()  uses AtomicInteger counter
 *       LEAST_CONNECTIONS → pickLeastConn() reads activeConns map
 *   - Submit a ProxyWorker to the thread pool per connection
 *       ProxyWorker opens socket to backend
 *       ProxyWorker starts two ConnectionPipe threads (one per direction)
 *       ConnectionPipe copies raw bytes: client↔backend
 *   - Track activeConns per backend for LeastConn accuracy
 *
 * Flow per connection:
 *   acceptLoop → handleConnection → [LbAlgorithm picks backend]
 *     → new ProxyWorker(clientSocket, backendIp, backendPort, activeConns)
 *       → new ConnectionPipe(clientIn,  backendOut, "client→backend")  [Thread A]
 *       → new ConnectionPipe(backendIn, clientOut,  "backend→client")  [Thread B]
 *       → activeConns++ on start, activeConns-- on close
 */
@Component
public class ProxyEngine {

    // vserver name → its live ServerSocket (the VIP listener)
    private final Map<String, ServerSocket> vserverListeners = new ConcurrentHashMap<>();

    // "ip:port" → active connection count
    // ProxyWorker increments/decrements this
    // pickLeastConn() reads this to decide which backend to pick
    private final Map<String, AtomicInteger> activeConns = new ConcurrentHashMap<>();

    // vserver name → round-robin position counter
    // pickRoundRobin() increments this atomically per connection
    private final Map<String, AtomicInteger> rrCounters = new ConcurrentHashMap<>();

    // Shared thread pool:
    //   - one thread per acceptLoop (one per running vserver)
    //   - one thread per ProxyWorker (one per active client connection)
    //   - two threads per ConnectionPipe inside each ProxyWorker
    private final ExecutorService threadPool = Executors.newCachedThreadPool();

    // =========================================================================
    // Public API — called by your REST controllers
    // =========================================================================

    /**
     * Starts a VIP listener for the given VirtualServer.
     *
     * What it does:
     *   1. Creates a ServerSocket bound to virtualServerIP:port
     *   2. Stores it in vserverListeners map
     *   3. Initialises round-robin counter and activeConns for each backend
     *   4. Submits acceptLoop() as a background task — never blocks the caller
     *
     * @throws IOException           if the VIP:port cannot be bound (VIP not on interface, port in use)
     * @throws IllegalStateException if no backend services are bound
     */
    public void startVServer(com.nekolb.lbv.Model.VirtualServer vs) throws IOException {
        String name = vs.getVirtualServerName();

        if (vserverListeners.containsKey(name)) {
            System.out.println("[ProxyEngine] Already running: " + name);
            return;
        }

        if (vs.getVirtualServerServices() == null || vs.getVirtualServerServices().isEmpty()) {
            throw new IllegalStateException(
                    "VServer '" + name + "' has no backend services. Bind at least one before starting.");
        }

        // Bind to the VIP — this is a real OS-level bind
        // The VIP must already exist on the network interface (added via ip addr add)
        InetAddress vip = InetAddress.getByName(vs.getVirtualServerIP());
        ServerSocket ss = new ServerSocket(vs.getPort(), 50, vip);
        vserverListeners.put(name, ss);

        // Set up round-robin counter for this vserver
        rrCounters.put(name, new AtomicInteger(0));

        // Set up activeConns counters for each backend service
        // These are shared with ProxyWorker instances via the activeConns map
        for (String service : vs.getVirtualServerServices()) {
            activeConns.putIfAbsent(service, new AtomicInteger(0));
        }

        // Submit accept loop — runs in background, never blocks here
        threadPool.submit(() -> acceptLoop(ss, vs));

        System.out.printf("[ProxyEngine] Started '%s' on %s:%d | backends=%s | algo=%s%n",
                name,
                vs.getVirtualServerIP(),
                vs.getPort(),
                vs.getVirtualServerServices(),
                vs.getLbAlgorithm());
    }

    /**
     * Stops a VIP listener by name.
     *
     * Closing the ServerSocket causes acceptLoop's ss.accept() to throw
     * SocketException, which exits the loop cleanly — no need for a flag.
     * Existing in-flight connections continue until their pipes close naturally.
     */
    public void stopVServer(String vserverName) {
        ServerSocket ss = vserverListeners.remove(vserverName);
        rrCounters.remove(vserverName);

        if (ss != null && !ss.isClosed()) {
            try {
                ss.close();
                System.out.println("[ProxyEngine] Stopped vserver: " + vserverName);
            } catch (IOException e) {
                System.err.println("[ProxyEngine] Error stopping: " + e.getMessage());
            }
        }
    }

    /**
     * Restarts a vserver — useful when services are rebound or algorithm changes.
     */
    public void restartVServer(VirtualServer vs) throws IOException {
        stopVServer(vs.getVirtualServerName());
        try {
            Thread.sleep(200); // brief pause to let the port release
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        startVServer(vs);
    }

    public boolean isRunning(String vserverName) {
        ServerSocket ss = vserverListeners.get(vserverName);
        return ss != null && !ss.isClosed();
    }

    // =========================================================================
    // Accept loop — one per running vserver, blocks on ss.accept()
    // =========================================================================

    private void acceptLoop(ServerSocket ss, com.nekolb.lbv.Model.VirtualServer vs) {
        System.out.printf("[AcceptLoop] '%s' listening on %s:%d%n",
                vs.getVirtualServerName(), vs.getVirtualServerIP(), vs.getPort());

        while (!ss.isClosed()) {
            try {
                // Blocks here until a client connects to the VIP
                Socket clientSocket = ss.accept();

                System.out.printf("[AcceptLoop] '%s' accepted connection from %s%n",
                        vs.getVirtualServerName(),
                        clientSocket.getRemoteSocketAddress());

                // Handle in background — this method returns immediately
                // so the accept loop can go straight back to waiting
                handleConnection(clientSocket, vs);

            } catch (IOException e) {
                if (ss.isClosed()) {
                    // Expected — stopVServer() closed the socket
                    System.out.printf("[AcceptLoop] '%s' shut down cleanly%n",
                            vs.getVirtualServerName());
                } else {
                    System.err.printf("[AcceptLoop] '%s' unexpected error: %s%n",
                            vs.getVirtualServerName(), e.getMessage());
                }
                break;
            }
        }
    }

    // =========================================================================
    // Connection handler — picks backend via LbAlgorithm, submits ProxyWorker
    // =========================================================================

    private void handleConnection(Socket clientSocket, com.nekolb.lbv.Model.VirtualServer vs) {
        List<String> services = vs.getVirtualServerServices();

        if (services == null || services.isEmpty()) {
            System.err.println("[ProxyEngine] No backends available for: " + vs.getVirtualServerName());
            closeQuietly(clientSocket);
            return;
        }

        // -------------------------------------------------------------------
        // LbAlgorithm enum drives backend selection here
        //   ROUND_ROBIN      → pickRoundRobin() uses rrCounters map
        //   LEAST_CONNECTIONS → pickLeastConn() reads activeConns map
        //                       activeConns is kept accurate by ProxyWorker
        // -------------------------------------------------------------------
        String backend = switch (vs.getLbAlgorithm()) {
            case ROUND_ROBIN       -> pickRoundRobin(vs.getVirtualServerName(), services);
            case LEAST_CONNECTIONS -> pickLeastConn(services);
        };

        // Backend is stored as "ip:port" — parse it
        String[] parts = backend.split(":");
        if (parts.length != 2) {
            System.err.println("[ProxyEngine] Invalid backend format (expected ip:port): " + backend);
            closeQuietly(clientSocket);
            return;
        }

        String backendIp = parts[0];
        int backendPort;
        try {
            backendPort = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            System.err.println("[ProxyEngine] Invalid port in backend: " + backend);
            closeQuietly(clientSocket);
            return;
        }

        // Get or create the activeConns counter for this backend
        // This counter is passed into ProxyWorker which will:
        //   increment it when the connection starts
        //   decrement it when the connection ends
        // pickLeastConn() reads these counters to make future routing decisions
        AtomicInteger connCounter = activeConns.computeIfAbsent(
                backend, k -> new AtomicInteger(0));

        // Submit ProxyWorker to thread pool — non-blocking
        // ProxyWorker will:
        //   1. Increment connCounter (activeConns++)
        //   2. Open a socket to backendIp:backendPort
        //   3. Start ConnectionPipe Thread A (client → backend)
        //   4. Start ConnectionPipe Thread B (backend → client)
        //   5. Wait for both pipes to finish
        //   6. Decrement connCounter (activeConns--)
        threadPool.submit(new ProxyWorker(clientSocket, backendIp, backendPort, connCounter));
    }

    // =========================================================================
    // Load balancing algorithms
    // =========================================================================

    /**
     * ROUND_ROBIN — picks backends in rotation using an AtomicInteger counter.
     *
     * Thread-safe: getAndIncrement() is atomic, no lock needed.
     * Math.abs() guards against counter overflow wrapping to negative.
     *
     * Example with 3 backends:
     *   connection 1 → counter=0 → index 0 % 3 = 0 → backend[0]
     *   connection 2 → counter=1 → index 1 % 3 = 1 → backend[1]
     *   connection 3 → counter=2 → index 2 % 3 = 2 → backend[2]
     *   connection 4 → counter=3 → index 3 % 3 = 0 → backend[0]  ↻
     */
    private String pickRoundRobin(String vserverName, List<String> services) {
        AtomicInteger counter = rrCounters.get(vserverName);
        int index = Math.abs(counter.getAndIncrement() % services.size());
        String picked = services.get(index);
        System.out.printf("[RoundRobin] '%s' → %s (index=%d)%n", vserverName, picked, index);
        return picked;
    }

    /**
     * LEAST_CONNECTIONS — picks the backend with the fewest active connections.
     *
     * activeConns map is kept accurate by ProxyWorker:
     *   ProxyWorker.run() → activeConns.incrementAndGet()  (connection opens)
     *   ProxyWorker.run() → activeConns.decrementAndGet()  (connection closes)
     *
     * Example with 2 backends:
     *   backend A: activeConns=5
     *   backend B: activeConns=2  ← picked
     */
    private String pickLeastConn(List<String> services) {
        String best = services.get(0);
        int bestCount = Integer.MAX_VALUE;

        for (String service : services) {
            int count = activeConns
                    .getOrDefault(service, new AtomicInteger(0))
                    .get();
            if (count < bestCount) {
                bestCount = count;
                best = service;
            }
        }

        System.out.printf("[LeastConn] picked %s (activeConns=%d)%n", best, bestCount);
        return best;
    }

    // =========================================================================
    // Status — for your REST API / UI dashboard
    // =========================================================================

    /** Returns running status for every known vserver. */
    public Map<String, Boolean> getAllVServerStatus() {
        Map<String, Boolean> status = new ConcurrentHashMap<>();
        vserverListeners.forEach((name, ss) -> status.put(name, !ss.isClosed()));
        return status;
    }

    /** Returns current active connection count per backend. */
    public Map<String, Integer> getActiveConnCounts() {
        Map<String, Integer> counts = new ConcurrentHashMap<>();
        activeConns.forEach((backend, counter) -> counts.put(backend, counter.get()));
        return counts;
    }

    // =========================================================================
    // Shutdown — Spring calls @PreDestroy when the application stops
    // =========================================================================

    @PreDestroy
    public void shutdown() {
        System.out.println("[ProxyEngine] Shutting down all vservers...");
        // Stop every listener — closes all ServerSockets, acceptLoops exit cleanly
        vserverListeners.keySet().forEach(this::stopVServer);
        threadPool.shutdown();
        try {
            if (!threadPool.awaitTermination(5, TimeUnit.SECONDS)) {
                threadPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            threadPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
        System.out.println("[ProxyEngine] Shutdown complete.");
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private void closeQuietly(Socket socket) {
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {}
    }
}