package com.limelight.nvstream.http;

import android.content.Context;
import android.content.ContextWrapper;
import com.limelight.binding.crypto.AndroidCryptoProvider;
import com.limelight.transfer.FileManifest;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.*;

/** Exercises the production Android client over real mutually authenticated TLS. */
public final class ClipboardTlsFixture implements AutoCloseable {
    public static final String ID = "12345678-1234-1234-1234-123456789abc";
    public static final long ORIGIN = 77;
    public final AtomicInteger connections = new AtomicInteger();
    public final AtomicInteger requests = new AtomicInteger();
    public final List<String> paths = new CopyOnWriteArrayList<>();
    public final CountDownLatch bodyStarted = new CountDownLatch(1);
    public final Map<Integer, byte[]> files = new ConcurrentHashMap<>();
    public volatile String fault = "";
    public volatile byte[] manifest;
    public volatile long responseDelayMs;
    public final ByteArrayOutputStream desktopUpload = new ByteArrayOutputStream();
    public volatile boolean desktopCompleted;
    public volatile String negotiatedGroup;
    private final String[] testGroups;
    public final AndroidCryptoProvider crypto;
    private final SSLServerSocket listener;
    private final SSLContext tlsContext;
    private final X509TrustManager trustManager;
    private final ExecutorService workers = Executors.newCachedThreadPool();
    private final List<Socket> sockets = new CopyOnWriteArrayList<>();
    private final File credentialsDirectory;
    private volatile boolean closed;

    public ClipboardTlsFixture(Context context, String... groups) throws Exception {
        testGroups = groups.clone();
        final File directory = new File(context.getCacheDir(), "clipboard-tls-" + UUID.randomUUID());
        credentialsDirectory = directory;
        if (!directory.mkdirs()) throw new IOException("Cannot create TLS fixture directory");
        crypto = new AndroidCryptoProvider(new ContextWrapper(context) {
            @Override public File getFilesDir() { return directory; }
        });
        X509Certificate certificate = crypto.getClientCertificate();
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null);
        store.setKeyEntry("fixture", crypto.getClientPrivateKey(), new char[0], new java.security.cert.Certificate[]{certificate});
        KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(store, new char[0]);
        TrustManager[] trust = {new X509TrustManager() {
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[]{certificate}; }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws java.security.cert.CertificateException { checkClientTrusted(chain, authType); }
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws java.security.cert.CertificateException {
                if (chain.length == 0 || !certificate.equals(chain[0])) throw new java.security.cert.CertificateException("Unexpected client");
            }
        }};
        SSLContext tls = testGroups.length == 0 ? SSLContext.getInstance("TLS")
                : SSLContext.getInstance("TLS", org.conscrypt.Conscrypt.newProvider());
        tls.init(managers.getKeyManagers(), trust, null);
        tlsContext = tls;
        trustManager = (X509TrustManager)trust[0];
        listener = (SSLServerSocket)tls.getServerSocketFactory().createServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1"));
        listener.setNeedClientAuth(true);
        workers.submit(() -> {
            while (!closed) {
                try {
                    SSLSocket socket = (SSLSocket)listener.accept();
                    sockets.add(socket);
                    workers.submit(() -> serve(socket));
                } catch (IOException ignored) { if (!closed) throw new IllegalStateException(ignored); }
            }
        });
    }

    public NvHTTP client() throws IOException {
        return new NvHTTP("127.0.0.1", listener.getLocalPort(), listener.getLocalPort(), "test", crypto.getClientCertificate(), crypto);
    }
    public okhttp3.OkHttpClient directClient() {
        return new okhttp3.OkHttpClient.Builder()
                .sslSocketFactory(tlsContext.getSocketFactory(), trustManager)
                .hostnameVerifier((host, session) -> "127.0.0.1".equals(host))
                .proxy(java.net.Proxy.NO_PROXY)
                .build();
    }
    public okhttp3.Request directRequest(int index) {
        return new okhttp3.Request.Builder()
                .url("https://127.0.0.1:" + listener.getLocalPort() + "/api/v2/clipboard/files/" + ID + "/" + index + "/content")
                .header("X-Clipboard-Origin", Long.toString(ORIGIN))
                .header("If-Match", "\"" + ID + ":" + index + "\"")
                .header("Accept-Encoding", "identity")
                .build();
    }
    public void setEntries(List<FileManifest.Entry> entries) throws IOException { manifest = FileManifest.encode(entries); }
    public static byte[] payload(int size) {
        byte[] bytes = new byte[size];
        for (int i = 0; i < bytes.length; ++i) bytes[i] = (byte)(i % 251);
        return bytes;
    }
    private static String line(InputStream input) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        int next;
        while ((next = input.read()) >= 0) {
            if (next == '\n') return result.toString("US-ASCII").replace("\r", "");
            result.write(next);
            if (result.size() > 16384) throw new IOException("Header too long");
        }
        return null;
    }
    private void serve(SSLSocket socket) {
        try (SSLSocket connection = socket) {
            connection.setSoTimeout(5000);
            if (testGroups.length > 0) {
                org.conscrypt.Conscrypt.setNamedGroups(connection, testGroups);
            }
            connection.startHandshake();
            if (testGroups.length > 0) {
                negotiatedGroup = org.conscrypt.Conscrypt.getGroupName(connection);
            }
            connections.incrementAndGet();
            InputStream input = new BufferedInputStream(connection.getInputStream());
            OutputStream output = connection.getOutputStream();
            while (!closed) {
                String request = line(input);
                if (request == null) return;
                String path = request.split(" ")[1];
                Map<String, String> headers = new HashMap<>();
                String header;
                while ((header = line(input)) != null && !header.isEmpty()) {
                    int colon = header.indexOf(':');
                    if (colon > 0) headers.put(header.substring(0, colon).toLowerCase(Locale.ROOT), header.substring(colon + 1).trim());
                }
                requests.incrementAndGet();
                paths.add(path);
                if (responseDelayMs > 0) Thread.sleep(responseDelayMs);
                if (path.startsWith("/resume?")) {
                    bodyStarted.countDown();
                    if ("drop".equals(fault)) return;
                    if ("short".equals(fault)) {
                        output.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n<".getBytes(StandardCharsets.US_ASCII));
                        output.flush();
                        return;
                    }
                    if ("stall".equals(fault)) {
                        connection.setSoTimeout(20000);
                        while (!closed && input.read() != -1) { }
                        return;
                    }
                    byte[] body = "<root status_code=\"200\"><resume>1</resume></root>"
                            .getBytes(StandardCharsets.US_ASCII);
                    output.write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length +
                            "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    output.write(body);
                    output.flush();
                    continue;
                }
                if (path.startsWith("/serverinfo?")) {
                    byte[] info = "<root status_code=\"200\"><appversion>7.1.431</appversion></root>"
                            .getBytes(StandardCharsets.US_ASCII);
                    output.write(("HTTP/1.1 200 OK\r\nContent-Length: " + info.length +
                            "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    output.flush();
                    bodyStarted.countDown();
                    if ("short".equals(fault) || ("shortFirst".equals(fault) && requests.get() == 1)) {
                        output.write(info, 0, info.length - 1);
                        output.flush();
                        return;
                    }
                    if ("stall".equals(fault)) {
                        while (!closed && input.read() != -1) { }
                        return;
                    }
                    for (byte value : info) {
                        output.write(value);
                        if ("trickle".equals(fault)) {
                            output.flush();
                            Thread.sleep(200);
                        }
                    }
                    output.flush();
                    continue;
                }
                if (path.startsWith("/api/files/desktop")) {
                    int length = Integer.parseInt(headers.getOrDefault("content-length", "0"));
                    if (length < 0 || length > FileManifest.MAX_CHUNK_BYTES) throw new IOException("Upload too large");
                    byte[] uploaded = new byte[length];
                    for (int offset = 0; offset < length;) {
                        int count = input.read(uploaded, offset, length - offset);
                        if (count < 0) throw new EOFException("Truncated upload");
                        offset += count;
                    }
                    if (!headers.containsKey("x-moonlight-transfer-token")) throw new IOException("Token missing");
                    StringBuilder hash = new StringBuilder();
                    for (byte b : MessageDigest.getInstance("SHA-256").digest(uploaded)) hash.append(String.format(Locale.ROOT, "%02x", b & 255));
                    String json = "{\"ok\":true}";
                    if (request.startsWith("PUT ")) {
                        if (!hash.toString().equals(headers.get("x-moonlight-chunk-sha256"))) throw new IOException("Chunk digest mismatch");
                        long offset = Long.parseLong(path.substring(path.indexOf("offset=") + 7));
                        if (offset != desktopUpload.size()) throw new IOException("Wrong upload offset");
                        desktopUpload.write(uploaded);
                    } else if (path.endsWith("/complete")) {
                        desktopCompleted = true;
                    } else {
                        json = "{\"id\":\"" + ID + "\",\"size\":" + length + ",\"sha256\":\"" + hash + "\"}";
                    }
                    byte[] response = json.getBytes(StandardCharsets.UTF_8);
                    output.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: " + response.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    output.write(response);
                    output.flush();
                    continue;
                }
                if (!Long.toString(ORIGIN).equals(headers.get("x-clipboard-origin"))) throw new IOException("Origin missing");
                byte[] body;
                String extra;
                if (path.endsWith("/manifest")) {
                    body = manifest;
                    StringBuilder hash = new StringBuilder();
                    for (byte b : MessageDigest.getInstance("SHA-256").digest(body)) hash.append(String.format(Locale.ROOT, "%02x", b & 255));
                    extra = "Content-Type: application/vnd.moonlight.file-manifest\r\nX-Clipboard-SHA256: " + hash + "\r\n";
                } else {
                    int index = Integer.parseInt(path.split("/")[6]);
                    body = files.get(index);
                    if (body == null) throw new IOException("Unknown file");
                    String etag = "\"" + ID + ":" + index + "\"";
                    if (!etag.equals(headers.get("if-match")) || !"identity".equals(headers.get("accept-encoding"))) throw new IOException("File headers missing");
                    if ("redirect".equals(fault)) {
                        output.write(("HTTP/1.1 302 Found\r\nLocation: /forbidden-redirect\r\nContent-Length: 0\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); output.flush(); continue;
                    }
                    extra = "Content-Type: application/octet-stream\r\nETag: " + ("etag".equals(fault) ? "\"wrong\"" : etag) +
                            "\r\nX-Clipboard-File-Size: " + (body.length + ("size".equals(fault) ? 1 : 0)) + "\r\n";
                    if ("encoding".equals(fault)) extra += "Content-Encoding: gzip\r\n";
                }
                output.write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length + "\r\n" + extra + "\r\n").getBytes(StandardCharsets.US_ASCII));
                output.flush();
                bodyStarted.countDown();
                if ("stall".equals(fault)) { while (!closed) Thread.sleep(10); return; }
                int length = "truncate".equals(fault) ? body.length / 2 : body.length;
                for (int offset = 0; offset < length; offset += 65536) output.write(body, offset, Math.min(65536, length - offset));
                output.flush();
                if ("truncate".equals(fault)) return;
            }
        } catch (Exception ignored) { /* Deliberate cancel/metadata rejection closes sockets. */ }
    }
    @Override public void close() throws Exception {
        closed = true;
        listener.close();
        for (Socket socket : sockets) socket.close();
        workers.shutdownNow();
        if (!workers.awaitTermination(5, TimeUnit.SECONDS)) throw new IOException("TLS fixture worker leaked");
        File[] generated = credentialsDirectory.listFiles();
        if (generated != null) for (File file : generated) {
            if (!file.delete()) throw new IOException("Cannot remove test credential");
        }
        if (!credentialsDirectory.delete()) throw new IOException("Cannot remove test credential directory");
    }
}
