package com.nekolb.lbv.Proxy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Copies bytes from one stream to another in a tight loop.
 *
 * One instance handles one direction of traffic:
 *   - Instance A: client inputStream  → backend outputStream
 *   - Instance B: backend inputStream → client outputStream
 *
 * Two of these run concurrently inside every ProxyWorker.
 */
public class ConnectionPipe implements Runnable {

    private static final int BUFFER_SIZE = 4096;

    private final InputStream in;
    private final OutputStream out;
    private final String label;

    public ConnectionPipe(InputStream in, OutputStream out, String label) {
        this.in = in;
        this.out = out;
        this.label = label;
    }

    @Override
    public void run() {
        byte[] buf = new byte[BUFFER_SIZE];
        int bytesRead;
        try {
            while ((bytesRead = in.read(buf)) != -1) {
                out.write(buf, 0, bytesRead);
                out.flush();
            }
        } catch (IOException e) {
            // Normal — one side closed the connection, pipe exits cleanly
            System.out.printf("[Pipe:%s] closed — %s%n", label, e.getMessage());
        }
    }
}