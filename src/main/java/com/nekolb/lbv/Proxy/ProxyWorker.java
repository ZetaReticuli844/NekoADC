package com.nekolb.lbv.Proxy;


import java.io.IOException;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Handles a single client connection end-to-end.
 *
 * Lifecycle per connection:
 *   1. activeConns.increment()         ← LeastConn reads this
 *   2. Open socket to chosen backend
 *   3. Start ConnectionPipe Thread A   ← client → backend
 *   4. Start ConnectionPipe Thread B   ← backend → client
 *   5. Wait for both pipes to finish
 *   6. activeConns.decrement()         ← LeastConn stays accurate
 *   7. Close client socket
 *
 * ProxyEngine submits one ProxyWorker per accepted connection
 * to its thread pool — the accept loop is never blocked.
 */
public class ProxyWorker implements Runnable {

    private final Socket clientSocket;
    private final String backendIp;
    private final int backendPort;

    /**
     * Shared counter for this specific backend (ip:port).
     * Incremented on connect, decremented on disconnect.
     * LeastConnectionsBalancer reads this to make routing decisions.
     */
    private final AtomicInteger activeConns;

    public ProxyWorker(Socket clientSocket,
                       String backendIp,
                       int backendPort,
                       AtomicInteger activeConns) {
        this.clientSocket = clientSocket;
        this.backendIp = backendIp;
        this.backendPort = backendPort;
        this.activeConns = activeConns;
    }

    @Override
    public void run() {
        activeConns.incrementAndGet();

        System.out.printf("[Worker] client=%s → backend=%s:%d (activeConns now=%d)%n",
                clientSocket.getRemoteSocketAddress(),
                backendIp,
                backendPort,
                activeConns.get());

        try (Socket backendSocket = new Socket(backendIp, backendPort)) {

            // Thread A: copies bytes from client → backend
            Thread clientToBackend = new Thread(new ConnectionPipe(
                    clientSocket.getInputStream(),
                    backendSocket.getOutputStream(),
                    "client→backend"
            ));

            // Thread B: copies bytes from backend → client
            Thread backendToClient = new Thread(new ConnectionPipe(
                    backendSocket.getInputStream(),
                    clientSocket.getOutputStream(),
                    "backend→client"
            ));

            clientToBackend.setDaemon(true);
            backendToClient.setDaemon(true);

            clientToBackend.start();
            backendToClient.start();

            // Block until both directions are done
            // (one side closing will cause the other pipe to exit too)
            clientToBackend.join();
            backendToClient.join();

        } catch (IOException e) {
            System.err.printf("[Worker] Failed connecting to backend %s:%d — %s%n",
                    backendIp, backendPort, e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[Worker] Interrupted");
        } finally {
            activeConns.decrementAndGet();
            System.out.printf("[Worker] connection closed → backend=%s:%d (activeConns now=%d)%n",
                    backendIp, backendPort, activeConns.get());
            closeQuietly(clientSocket);
        }
    }

    private void closeQuietly(Socket socket) {
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {}
    }
}
