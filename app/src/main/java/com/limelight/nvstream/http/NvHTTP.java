package com.limelight.nvstream.http;

import android.annotation.SuppressLint;
import android.os.Build;
import android.os.CancellationSignal;
import android.text.TextUtils;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.LongConsumer;
import java.io.Reader;
import java.io.StringReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.ProtocolException;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.MessageDigest;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.LinkedList;
import java.util.ListIterator;
import java.util.Stack;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;
import org.json.JSONException;
import org.json.JSONObject;

import com.limelight.BuildConfig;
import com.limelight.LimeLog;
import com.limelight.nvstream.ConnectionContext;
import com.limelight.transfer.FileManifest;
import com.limelight.transfer.FileStreamCopy;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.utils.RazerUtils;

import okhttp3.Call;
import okhttp3.ConnectionPool;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.MediaType;
import okhttp3.Response;
import okhttp3.ResponseBody;


public class NvHTTP {
    private String uniqueId;
    private PairingManager pm;
    private LimelightCryptoProvider cryptoProvider;

    private static final int DEFAULT_HTTPS_PORT = 47984;
    public static final int DEFAULT_HTTP_PORT = 47989;
    public static final int SHORT_CONNECTION_TIMEOUT = 3000;
    public static final int LONG_CONNECTION_TIMEOUT = 5000;
    public static final int READ_TIMEOUT = 7000;
    private static final int LONG_PROBE_TIMEOUT_MS = 10000;
    static final int MAX_SERVER_INFO_BYTES = 256 * 1024;
    private static final int MAX_CONTROL_XML_BYTES = 16 * 1024 * 1024;

    // Bound the entire call, including TLS and slow partial responses. Pairing has
    // its own lifecycle because waiting for a user to enter a PIN is intentional.
    static OkHttpClient sessionClient(OkHttpClient base, String verb) {
        int seconds = "launch".equals(verb) ? 120 : "resume".equals(verb) ? 15 : 30;
        return base.newBuilder()
                .callTimeout(seconds, TimeUnit.SECONDS)
                .readTimeout(seconds, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .followRedirects(false)
                .build();
    }

    // Print URL and content to logcat on debug builds
    private static boolean verbose = BuildConfig.DEBUG;

    private HttpUrl baseUrlHttp;

    private int httpsPort;
    private String discoveredHostId;
    
    private OkHttpClient httpClientLongConnectTimeout;
    private OkHttpClient httpClientLongConnectNoReadTimeout;
    private OkHttpClient httpClientShortConnectTimeout;

    private X509TrustManager defaultTrustManager;
    private X509TrustManager trustManager;
    private X509KeyManager keyManager;
    private volatile X509Certificate serverCert;
    private final NvHttpTlsState tlsState = new NvHttpTlsState();
    private final NvHttpTlsState fileTlsState = new NvHttpTlsState();
    private OkHttpClient fileTransferClient;

    private String clientName;
    private final java.util.Set<Call> pendingCalls =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile boolean requestsCanceled;
    private boolean trackPendingRequests;
    private volatile InetAddress connectedAddress;

    /** The actual direct peer selected by the last successful control request. */
    public InetAddress getConnectedAddress() {
        return connectedAddress;
    }

    /** Apply before the first call on a dedicated, single-attempt instance. */
    public void useRoute(android.net.Network network) {
        if (network == null) return;
        httpClientLongConnectTimeout = onRoute(httpClientLongConnectTimeout, network);
        httpClientShortConnectTimeout = onRoute(httpClientShortConnectTimeout, network);
        httpClientLongConnectNoReadTimeout = onRoute(httpClientLongConnectNoReadTimeout, network);
    }

    private static OkHttpClient onRoute(OkHttpClient base, android.net.Network network) {
        return base.newBuilder()
                .dns(host -> java.util.Arrays.asList(network.getAllByName(host)))
                .socketFactory(network.getSocketFactory())
                .build();
    }

    public void trackPendingRequests() {
        trackPendingRequests = true;
    }

    public void finishTrackingRequests() {
        trackPendingRequests = false;
        pendingCalls.clear();
    }

    /** Cancels only requests created by this transport instance. */
    public void cancelPendingRequests() {
        requestsCanceled = true;
        for (Call call : pendingCalls) {
            call.cancel();
        }
    }

    public void setClientName(String clientName) {
        this.clientName = clientName;
    }

    void setServerCert(X509Certificate serverCert) {
        this.serverCert = serverCert;
        tlsState.invalidate();
        fileTlsState.invalidate();
        fileTlsState.setSessionReuseEnabled("1");
        if (fileTransferClient != null) { fileTransferClient.connectionPool().evictAll(); }
    }

    private static X509TrustManager getDefaultTrustManager() {
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init((KeyStore) null);

            for (TrustManager tm : tmf.getTrustManagers()) {
                if (tm instanceof X509TrustManager) {
                    return (X509TrustManager) tm;
                }
            }
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        } catch (KeyStoreException e) {
            throw new RuntimeException(e);
        }

        throw new IllegalStateException("No X509 trust manager found");
    }

    /**
     * Builds the mutual-TLS state used by GameStream.
     *
     * <p>Publicly trusted hosts use Android's default trust manager. Self-signed host
     * certificates are accepted only when they exactly equal the certificate persisted during
     * pairing; hostname relaxation is likewise limited to that exact pinned certificate.</p>
     */
    @SuppressLint("CustomX509TrustManager")
    private void initializeHttpState(final LimelightCryptoProvider cryptoProvider) {
        keyManager = new X509KeyManager() {
            public String chooseClientAlias(String[] keyTypes,
                    Principal[] issuers, Socket socket) { return "Limelight-RSA"; }
            public String chooseServerAlias(String keyType, Principal[] issuers,
                    Socket socket) { return null; }
            public X509Certificate[] getCertificateChain(String alias) {
                return new X509Certificate[] {cryptoProvider.getClientCertificate()};
            }
            public String[] getClientAliases(String keyType, Principal[] issuers) { return null; }
            public PrivateKey getPrivateKey(String alias) {
                return cryptoProvider.getClientPrivateKey();
            }
            public String[] getServerAliases(String keyType, Principal[] issuers) { return null; }
        };

        defaultTrustManager = getDefaultTrustManager();
        trustManager = new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
            public void checkClientTrusted(X509Certificate[] certs, String authType) {
                throw new IllegalStateException("Should never be called");
            }
            public void checkServerTrusted(X509Certificate[] certs, String authType) throws CertificateException {
                try {
                    // Try the default trust manager first to allow pairing with certificates
                    // that chain up to a trusted root CA. This will raise CertificateException
                    // if the certificate is not trusted (expected for GFE's self-signed certs).
                    defaultTrustManager.checkServerTrusted(certs, authType);
                } catch (CertificateException e) {
                    // Check the server certificate if we've paired to this host
                    if (certs.length == 1 && NvHTTP.this.serverCert != null) {
                        if (!certs[0].equals(NvHTTP.this.serverCert)) {
                            throw new CertificateException("Certificate mismatch");
                        }
                    }
                    else {
                        // The cert chain doesn't look like a self-signed cert or we don't have
                        // a certificate pinned, so re-throw the original validation error.
                        throw e;
                    }
                }
            }
        };

        HostnameVerifier hv = new HostnameVerifier() {
            public boolean verify(String hostname, SSLSession session) {
                try {
                    Certificate[] certificates = session.getPeerCertificates();
                    if (certificates.length == 1 && certificates[0].equals(NvHTTP.this.serverCert)) {
                        // Allow any hostname if it's our pinned cert
                        return true;
                    }
                } catch (SSLPeerUnverifiedException e) {
                    LimeLog.warning(
                            "Unable to inspect the host certificate",
                            e);
                }

                // Fall back to default HostnameVerifier for validating CA-issued certs
                return HttpsURLConnection.getDefaultHostnameVerifier().verify(hostname, session);
            }
        };

        httpClientLongConnectTimeout = new OkHttpClient.Builder()
                .connectionPool(new ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
                .hostnameVerifier(hv)
                .followRedirects(false)
                .followSslRedirects(false)
                .readTimeout(READ_TIMEOUT, TimeUnit.MILLISECONDS)
                .connectTimeout(LONG_CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS)
                .proxy(Proxy.NO_PROXY)
                .build();

        fileTransferClient = httpClientLongConnectTimeout.newBuilder()
                .connectionPool(new ConnectionPool(4, 60, TimeUnit.SECONDS))
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build();
        fileTlsState.setSessionReuseEnabled("1");

        httpClientShortConnectTimeout = httpClientLongConnectTimeout.newBuilder()
                .callTimeout(4, TimeUnit.SECONDS)
                .connectTimeout(SHORT_CONNECTION_TIMEOUT, TimeUnit.MILLISECONDS)
                .build();

        httpClientLongConnectNoReadTimeout = httpClientLongConnectTimeout.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .build();
    }

    public HttpUrl getHttpsUrl(boolean likelyOnline) throws IOException {
        if (httpsPort == 0) {
            // Fetch the HTTPS port if we don't have it already
            String discovery = openHttpConnectionToString(likelyOnline ? httpClientLongConnectTimeout : httpClientShortConnectTimeout,
                    baseUrlHttp, "serverinfo");
            discoveredHostId = serverIdentity(discovery);
            httpsPort = getHttpsPort(discovery);
        }

        return new HttpUrl.Builder().scheme("https").host(baseUrlHttp.host()).port(httpsPort).build();
    }
    
    public NvHTTP(
            String address,
            int port,
            int httpsPort,
            String uniqueId,
            X509Certificate serverCert,
            LimelightCryptoProvider cryptoProvider) throws IOException {
        this(
                new ComputerDetails.AddressTuple(address, port),
                httpsPort,
                uniqueId,
                serverCert,
                cryptoProvider);
    }

    public NvHTTP(ComputerDetails.AddressTuple address, int httpsPort, String uniqueId, X509Certificate serverCert, LimelightCryptoProvider cryptoProvider) throws IOException {
        // Use the same UID for all Moonlight clients so we can quit games
        // started by other Moonlight clients.
        this.uniqueId = "0123456789ABCDEF";

        this.serverCert = serverCert;
        this.cryptoProvider = cryptoProvider;

        initializeHttpState(cryptoProvider);

        this.httpsPort = httpsPort;

        try {
            // If this is an IPv4-mapped IPv6 address, OkHTTP will choke on it if it's
            // in IPv6 form, because InetAddress.getByName() will return an Inet4Address
            // for what OkHTTP thinks is an IPv6 address. Normalize it into IPv4 form
            // to avoid triggering this bug.
            String addressString = address.address;
            if (addressString.contains(":") && addressString.contains(".")) {
                InetAddress addr = InetAddress.getByName(addressString);
                if (addr instanceof Inet4Address) {
                    addressString = ((Inet4Address)addr).getHostAddress();
                }
            }

            this.baseUrlHttp = new HttpUrl.Builder()
                    .scheme("http")
                    .host(addressString)
                    .port(address.port)
                    .build();
        } catch (IllegalArgumentException e) {
            // Encapsulate IllegalArgumentException into IOException for callers to handle more easily
            throw new IOException(e);
        }
    }

    static String getXmlString(Reader r, String tagname, boolean throwIfMissing) throws XmlPullParserException, IOException {
        XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
        factory.setNamespaceAware(true);
        XmlPullParser xpp = factory.newPullParser();

        xpp.setInput(r);
        int eventType = xpp.getEventType();
        Stack<String> currentTag = new Stack<String>();
        
        while (eventType != XmlPullParser.END_DOCUMENT) {
            switch (eventType) {
            case (XmlPullParser.START_TAG):
                if (xpp.getName().equals("root")) {
                    verifyResponseStatus(xpp);
                }
                currentTag.push(xpp.getName());
                break;
            case (XmlPullParser.END_TAG):
                currentTag.pop();
                break;
            case (XmlPullParser.TEXT):
                if (!currentTag.empty() && currentTag.peek().equals(tagname)) {
                    return xpp.getText();
                }
                break;
            }
            eventType = xpp.next();
        }

        if (throwIfMissing) {
            // We throw an XmlPullParserException here for ease of handling in all the various callers.
            // We could also throw an IOException, but some callers expect those in cases where the
            // host may not be reachable. We want to distinguish unreachable hosts vs. hosts that
            // are returning garbage XML to us, so we use XmlPullParserException instead.
            throw new XmlPullParserException("Missing mandatory field in host response: "+tagname);
        }

        return null;
    }

    static String getXmlString(String str, String tagname, boolean throwIfMissing) throws XmlPullParserException, IOException {
        return getXmlString(new StringReader(str), tagname, throwIfMissing);
    }
    
    private static void verifyResponseStatus(XmlPullParser xpp) throws HostHttpResponseException {
        // We use Long.parseLong() because in rare cases GFE can send back a status code of
        // 0xFFFFFFFF, which will cause Integer.parseInt() to throw a NumberFormatException due
        // to exceeding Integer.MAX_VALUE. We'll get the desired error code of -1 by just casting
        // the resulting long into an int.
        int statusCode;
        try {
            statusCode = (int) Long.parseLong(xpp.getAttributeValue(XmlPullParser.NO_NAMESPACE, "status_code"));
        } catch (NumberFormatException malformed) {
            throw new HostHttpResponseException(-1, "Invalid XML response status");
        }
        if (statusCode != 200) {
            String statusMsg = xpp.getAttributeValue(XmlPullParser.NO_NAMESPACE, "status_message");
            if (statusCode == -1 && "Invalid".equals(statusMsg)) {
                // Special case handling an audio capture error which GFE doesn't
                // provide any useful status message for.
                statusCode = 418;
                statusMsg = "Missing audio capture device. Reinstall GeForce Experience.";
            }
            throw new HostHttpResponseException(statusCode, statusMsg);
        }
    }
    
    /** Keep transport provenance with the response, even across a pairing fallback. */
    public static final class ServerInfoResponse {
        public final String xml;
        private final boolean authenticated;

        private ServerInfoResponse(String xml, boolean authenticated) {
            this.xml = xml;
            this.authenticated = authenticated;
        }
    }

    private static String serverIdentity(String xml) throws IOException {
        try {
            String id = getXmlString(xml, "uniqueid", true);
            if (id.trim().isEmpty()) throw new IOException("Empty host identity");
            return id;
        } catch (XmlPullParserException malformed) {
            throw new IOException("Invalid host identity", malformed);
        }
    }

    static void verifyDiscoveredHost(String expected, String xml) throws IOException {
        if (expected != null && !expected.equalsIgnoreCase(serverIdentity(xml))) {
            throw new IOException("Discovery and authenticated host identities differ");
        }
    }

    public String getServerInfo(boolean likelyOnline) throws IOException, XmlPullParserException {
        return fetchServerInfo(likelyOnline, true).xml;
    }

    /** An automatic resume must never fall back to unauthenticated host information. */
    public ServerInfoResponse getPairedServerInfo() throws IOException, XmlPullParserException {
        if (serverCert == null) throw new HostHttpResponseException(401, "Pairing required");
        return fetchServerInfo(true, false);
    }

    public ComputerDetails probePairedHost() throws IOException, XmlPullParserException {
        if (serverCert == null) throw new HostHttpResponseException(401, "Pairing required");
        return getComputerDetails(fetchServerInfo(false, false));
    }

    private ServerInfoResponse fetchServerInfo(boolean likelyOnline, boolean allowPairingFallback)
            throws IOException, XmlPullParserException {
        String resp;

        // If we believe the PC is online, give it a little extra time to respond
        OkHttpClient client = likelyOnline ? httpClientLongConnectTimeout : httpClientShortConnectTimeout;
        
        // When we have a pinned cert, use HTTPS to fetch serverinfo and fall back on cert mismatch
        if (serverCert != null) {
            try {
                try {
                    resp = openHttpConnectionToString(client, getHttpsUrl(likelyOnline), "serverinfo");
                } catch (SSLHandshakeException e) {
                    // Detect if we failed due to a server cert mismatch
                    if (e.getCause() instanceof CertificateException) {
                        // Jump to the GfeHttpResponseException exception handler to retry
                        // over HTTP which will allow us to pair again to update the cert
                        throw new HostHttpResponseException(401, "Server certificate mismatch");
                    }
                    else {
                        throw e;
                    }
                }

                // This will throw an exception if the request came back with a failure status.
                // We want this because it will throw us into the HTTP case if the client is unpaired.
                getServerVersion(resp);
                verifyDiscoveredHost(discoveredHostId, resp);
                tlsState.setSessionReuseEnabled(
                        getXmlString(resp, "TlsSessionResumption", false));
            }
            catch (HostHttpResponseException e) {
                if (e.getErrorCode() == 401) {
                    // Cert validation error - fall back to HTTP
                    tlsState.invalidate();
                    if (!allowPairingFallback) throw e;
                    return new ServerInfoResponse(openHttpConnectionToString(client, baseUrlHttp, "serverinfo"), false);
                }

                // If it's not a cert validation error, throw it
                throw e;
            }

            return new ServerInfoResponse(resp, true);
        }
        else {
            // No pinned cert, so use HTTP
            return new ServerInfoResponse(openHttpConnectionToString(client, baseUrlHttp, "serverinfo"), false);
        }
    }

    private static ComputerDetails.AddressTuple makeTuple(String address, int port) {
        if (address == null) {
            return null;
        }

        return new ComputerDetails.AddressTuple(address, port);
    }

    public ComputerDetails getComputerDetails(ServerInfoResponse response) throws IOException, XmlPullParserException {
        String serverInfo = response.xml;
        ComputerDetails details = new ComputerDetails();

        details.name = getXmlString(serverInfo, "hostname", false);
        if (details.name == null || details.name.isEmpty()) {
            details.name = "UNKNOWN";
        }

        // UUID is mandatory to determine which machine is responding
        details.uuid = serverIdentity(serverInfo);

        details.httpsPort = getHttpsPort(serverInfo);

        details.macAddress = getXmlString(serverInfo, "mac", false);

        // FIXME: Do we want to use the current port?
        details.localAddress = makeTuple(getXmlString(serverInfo, "LocalIP", false), baseUrlHttp.port());

        // This is missing on on recent GFE versions, but it's present on Sunshine
        details.externalPort = getExternalPort(serverInfo);
        details.remoteAddress = makeTuple(getXmlString(serverInfo, "ExternalIP", false), details.externalPort);

        details.pairState = getPairState(response);
        details.runningGameId = getCurrentGame(serverInfo);

        // The MJOLNIR codename was used by GFE but never by any third-party server
        details.nvidiaServer = getXmlString(serverInfo, "state", true).contains("MJOLNIR");

        // We could reach it so it's online
        details.state = ComputerDetails.State.ONLINE;

        return details;
    }

    public ComputerDetails getComputerDetails(boolean likelyOnline) throws IOException, XmlPullParserException {
        return getComputerDetails(fetchServerInfo(likelyOnline, true));
    }

    private OkHttpClient withClientTls(OkHttpClient client) {
        return (client == fileTransferClient ? fileTlsState : tlsState).apply(client, keyManager, trustManager);
    }

    private HttpUrl getCompleteUrl(HttpUrl baseUrl, String path, String query) {

        if(TextUtils.isEmpty(clientName)){
            return baseUrl.newBuilder()
                    .addPathSegment(path)
                    .query(query)
                    .addQueryParameter("uniqueid", uniqueId)
                    .addQueryParameter("uuid", UUID.randomUUID().toString())
                    .build();
        }
        return baseUrl.newBuilder()
                .addPathSegment(path)
                .query(query)
                .addQueryParameter("uniqueid", uniqueId)
                .addQueryParameter("uuid", UUID.randomUUID().toString())
                .addQueryParameter("clientname", clientName)
                .build();
    }

    private ResponseBody openHttpConnection(OkHttpClient client, HttpUrl baseUrl, String path) throws IOException {
        return openHttpConnection(client, baseUrl, path, null);
    }

    // Read timeout should be enabled for any HTTP query that requires no outside action
    // on the GFE server. Examples of queries that DO require outside action are launch, resume, and quit.
    // The initial pair query does require outside action (user entering a PIN) but subsequent pairing
    // queries do not.
    private ResponseBody openHttpConnection(OkHttpClient client, HttpUrl baseUrl, String path, String query) throws IOException {
        final long requestStarted = BuildConfig.DEBUG ? System.nanoTime() : 0;
        HttpUrl completeUrl = getCompleteUrl(baseUrl, path, query);
        Request request = new Request.Builder().url(completeUrl).get().build();
        if (client == httpClientLongConnectTimeout &&
                ("serverinfo".equals(path) || "applist".equals(path))) {
            client = client.newBuilder().callTimeout(LONG_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS).build();
        }
        if (requestsCanceled || Thread.currentThread().isInterrupted()) {
            throw new java.io.InterruptedIOException("Control request canceled");
        }
        // Capture the route only for control traffic. File transfers have independent
        // connection pools and must not change the address selected for streaming.
        Call call = withClientTls(client).newBuilder().addNetworkInterceptor(chain -> {
            InetAddress peer = chain.connection().route().socketAddress().getAddress();
            Response response = chain.proceed(chain.request());
            if (response.isSuccessful()) {
                connectedAddress = peer;
            }
            return response;
        }).build().newCall(request);
        if (trackPendingRequests) {
            pendingCalls.add(call);
        }
        if (requestsCanceled || Thread.currentThread().isInterrupted()) {
            call.cancel();
        }
        Response response = OkHttpCalls.execute(call);
        if (BuildConfig.DEBUG) {
            LimeLog.info("HTTP timing " + path + ": headers=" +
                    (System.nanoTime() - requestStarted) / 1_000_000 + " ms");
        }

        ResponseBody body = response.body();
        
        if (response.isSuccessful()) {
            return body;
        }
        
        // Unsuccessful, so close the response body
        if (body != null) {
            body.close();
        }
        
        if (response.code() == 404) {
            throw new FileNotFoundException(completeUrl.encodedPath());
        }
        else {
            throw new HostHttpResponseException(response.code(), response.message());
        }
    }

    private String openHttpConnectionToString(OkHttpClient client, HttpUrl baseUrl, String path) throws IOException {
        return openHttpConnectionToString(client, baseUrl, path, null);
    }

    static String readControlXml(ResponseBody body, String path) throws IOException {
        int limit = "serverinfo".equals(path) ? MAX_SERVER_INFO_BYTES : MAX_CONTROL_XML_BYTES;
        // Bound decoded bytes as well as Content-Length, preserving BOM and charset handling.
        byte[] bytes = readResponseBodyBytes(body, limit);
        try (ResponseBody copy = ResponseBody.create(bytes, body.contentType())) {
            return copy.string();
        }
    }

    private String readControlResponse(OkHttpClient client, HttpUrl baseUrl, String path, String query) throws IOException {
        final long start = System.nanoTime();
        try (ResponseBody body = openHttpConnection(client, baseUrl, path, query)) {
            try {
                return readControlXml(body, path);
            } catch (EOFException | ProtocolException truncated) {
                // A short, fixed-length /serverinfo body can make a reachable host appear
                // offline. Retry this read-only probe once, never a state-changing request.
                if (!"serverinfo".equals(path) || body.contentLength() < 0 ||
                        requestsCanceled || Thread.currentThread().isInterrupted()) {
                    throw truncated;
                }
                long budgetMs = client == httpClientLongConnectTimeout
                        ? LONG_PROBE_TIMEOUT_MS : client.callTimeoutMillis();
                long remainingMs = budgetMs - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                if (remainingMs <= 0) {
                    throw truncated;
                }
                client = client.newBuilder().callTimeout(remainingMs, TimeUnit.MILLISECONDS).build();
            }
        }
        try (ResponseBody retry = openHttpConnection(client, baseUrl, path, query)) {
            return readControlXml(retry, path);
        }
    }

    private String openHttpConnectionToString(OkHttpClient client, HttpUrl baseUrl, String path, String query) throws IOException {
        final long requestStarted = BuildConfig.DEBUG ? System.nanoTime() : 0;
        try {
            String respString = readControlResponse(client, baseUrl, path, query);
            if (BuildConfig.DEBUG) {
                // Query strings contain session keys; timing identifies only the operation.
                LimeLog.info("HTTP timing " + path + ": complete=" +
                        (System.nanoTime() - requestStarted) / 1_000_000 + " ms");
            }

            if (verbose && !path.equals("serverinfo")) {
                HttpUrl completeUrl = getCompleteUrl(
                        baseUrl,
                        path,
                        query);
                LimeLog.info(formatRequestForVerboseLog(
                        completeUrl,
                        path) + " -> " +
                        formatResponseForVerboseLog(path, respString));
            }

            return respString;
        } catch (IOException e) {
            if (verbose && !path.equals("serverinfo")) {
                HttpUrl completeUrl = getCompleteUrl(
                        baseUrl,
                        path,
                        query);
                LimeLog.warning(
                        formatRequestForVerboseLog(completeUrl, path) +
                                " request failed",
                        e);
            }
            
            throw e;
        }
    }

    public String getServerVersion(String serverInfo) throws XmlPullParserException, IOException {
        // appversion is present in all supported GFE versions
        return getXmlString(serverInfo, "appversion", true);
    }

    public PairingManager.PairState getPairState() throws IOException, XmlPullParserException {
        return getPairState(fetchServerInfo(true, true));
    }

    private static PairState getPairState(ServerInfoResponse response) throws IOException, XmlPullParserException {
        // HTTP is discovery-only. A self-reported PairStatus must never authorize a launch.
        return response.authenticated && "1".equals(getXmlString(response.xml, "PairStatus", true)) ?
                PairState.PAIRED : PairState.NOT_PAIRED;
    }
    
    public long getMaxLumaPixelsH264(String serverInfo) throws XmlPullParserException, IOException {
        // MaxLumaPixelsH264 wasn't present on old GFE versions
        String str = getXmlString(serverInfo, "MaxLumaPixelsH264", false);
        if (str != null) {
            try {
                return Long.parseLong(str);
            } catch (NumberFormatException malformed) {
                throw new IOException("Invalid server capability", malformed);
            }
        } else {
            return 0;
        }
    }
    
    public long getMaxLumaPixelsHEVC(String serverInfo) throws XmlPullParserException, IOException {
        // MaxLumaPixelsHEVC wasn't present on old GFE versions
        String str = getXmlString(serverInfo, "MaxLumaPixelsHEVC", false);
        if (str != null) {
            try {
                return Long.parseLong(str);
            } catch (NumberFormatException malformed) {
                throw new IOException("Invalid server capability", malformed);
            }
        } else {
            return 0;
        }
    }

    // Possible meaning of bits
    // Bit 0: H.264 Baseline
    // Bit 1: H.264 High
    // ----
    // Bit 8: HEVC Main
    // Bit 9: HEVC Main10
    // Bit 10: HEVC Main10 4:4:4
    // Bit 11: ???
    public long getServerCodecModeSupport(String serverInfo) throws XmlPullParserException, IOException {
        // ServerCodecModeSupport wasn't present on old GFE versions
        String str = getXmlString(serverInfo, "ServerCodecModeSupport", false);
        if (str != null) {
            try {
                return Long.parseLong(str);
            } catch (NumberFormatException malformed) {
                throw new IOException("Invalid server capability", malformed);
            }
        } else {
            return 0;
        }
    }
    
    public String getGpuType(String serverInfo) throws XmlPullParserException, IOException {
        // ServerCodecModeSupport wasn't present on old GFE versions
        return getXmlString(serverInfo, "gputype", false);
    }

    public String getGfeVersion(String serverInfo) throws XmlPullParserException, IOException {
        // ServerCodecModeSupport wasn't present on old GFE versions
        return getXmlString(serverInfo, "GfeVersion", false);
    }
    
    public boolean supports4K(String serverInfo) throws XmlPullParserException, IOException {
        // Only allow 4K on GFE 3.x. GfeVersion wasn't present on very old versions of GFE.
        String gfeVersionStr = getXmlString(serverInfo, "GfeVersion", false);
        if (gfeVersionStr == null || gfeVersionStr.startsWith("2.")) {
            return false;
        }

        return true;
    }

    public int getCurrentGame(String serverInfo) throws IOException, XmlPullParserException {
        // GFE 2.8 started keeping currentgame set to the last game played. As a result, it no longer
        // has the semantics that its name would indicate. To contain the effects of this change as much
        // as possible, we'll force the current game to zero if the server isn't in a streaming session.
        if (getXmlString(serverInfo, "state", true).endsWith("_SERVER_BUSY")) {
            try {
                return Integer.parseInt(getXmlString(serverInfo, "currentgame", true));
            } catch (NumberFormatException malformed) {
                throw new IOException("Invalid active application ID", malformed);
            }
        }
        else {
            return 0;
        }
    }

    public int getHttpsPort(String serverInfo) {
        try {
            int port = Integer.parseInt(getXmlString(serverInfo, "HttpsPort", true));
            return port > 0 && port <= 65535 ? port : DEFAULT_HTTPS_PORT;
        } catch (NumberFormatException malformed) {
            return DEFAULT_HTTPS_PORT;
        } catch (XmlPullParserException e) {
            LimeLog.warning(
                    "Unable to parse the host HTTPS port",
                    e);
            return DEFAULT_HTTPS_PORT;
        } catch (IOException e) {
            LimeLog.warning(
                    "Unable to read the host HTTPS port",
                    e);
            return DEFAULT_HTTPS_PORT;
        }
    }

    public int getExternalPort(String serverInfo) {
        // This is an extension which is not present in GFE. It is present for Sunshine to be able
        // to support dynamic HTTP WAN ports without requiring the user to manually enter the port.
        try {
            int port = Integer.parseInt(getXmlString(serverInfo, "ExternalPort", true));
            return port > 0 && port <= 65535 ? port : baseUrlHttp.port();
        } catch (NumberFormatException malformed) {
            return baseUrlHttp.port();
        } catch (XmlPullParserException e) {
            // Expected on non-Sunshine servers
            return baseUrlHttp.port();
        } catch (IOException e) {
            LimeLog.warning(
                    "Unable to read the host external port",
                    e);
            return baseUrlHttp.port();
        }
    }

    /**
     * Get an app by ID
     * @param appId The ID of the app
     * @see #getAppByName(String) for alternative.
     * @return app details, or null if no app with that ID exists
     */
    public NvApp getAppById(int appId) throws IOException, XmlPullParserException {
        LinkedList<NvApp> appList = getAppList();
        for (NvApp appFromList : appList) {
            if (appFromList.getAppId() == appId) {
                return appFromList;
            }
        }
        return null;
    }

    /**
     * Get an app by name
     * NOTE: It is perfectly valid for multiple apps to have the same name,
     * this function will only return the first one it finds.
     * Consider using getAppById instead.
     * @param appName The name of the app
     * @see #getAppById(int) for alternative.
     * @return app details, or null if no app with that name exists
     */
    public NvApp getAppByName(String appName) throws IOException, XmlPullParserException {
        LinkedList<NvApp> appList = getAppList();
        for (NvApp appFromList : appList) {
            if (appFromList.getAppName().equalsIgnoreCase(appName)) {
                return appFromList;
            }
        }
        return null;
    }

    public PairingManager getPairingManager() {
        if (pm == null) {
            pm = new PairingManager(this, cryptoProvider);
        }
        return pm;
    }
    
    public static LinkedList<NvApp> getAppListByReader(Reader r) throws XmlPullParserException, IOException {
        XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
        factory.setNamespaceAware(true);
        XmlPullParser xpp = factory.newPullParser();

        xpp.setInput(r);
        int eventType = xpp.getEventType();
        LinkedList<NvApp> appList = new LinkedList<NvApp>();
        Stack<String> currentTag = new Stack<String>();
        boolean rootTerminated = false;

        while (eventType != XmlPullParser.END_DOCUMENT) {
            switch (eventType) {
            case (XmlPullParser.START_TAG):
                if (xpp.getName().equals("root")) {
                    verifyResponseStatus(xpp);
                }
                currentTag.push(xpp.getName());
                if (xpp.getName().equals("App")) {
                    appList.addLast(new NvApp());
                }
                break;
            case (XmlPullParser.END_TAG):
                currentTag.pop();
                if (xpp.getName().equals("root")) {
                    rootTerminated = true;
                }
                break;
            case (XmlPullParser.TEXT):
                if (currentTag.empty() || appList.isEmpty() || currentTag.size() < 2 ||
                        !"App".equals(currentTag.get(currentTag.size() - 2))) {
                    break;
                }
                NvApp app = appList.getLast();
                if (currentTag.peek().equals("AppTitle")) {
                    app.setAppName(xpp.getText());
                } else if (currentTag.peek().equals("ID")) {
                    app.setAppId(xpp.getText());
                } else if (currentTag.peek().equals("IsHdrSupported")) {
                    app.setHdrSupported(xpp.getText().equals("1"));
                }else if (currentTag.peek().equals("CustomImagePath")) {//兼容雷蛇
                    app.setCustomImagePath(xpp.getText());
                }
                break;
            }
            eventType = xpp.next();
        }
        
        // Throw a malformed XML exception if we've not seen the root tag ended
        if (!rootTerminated) {
            throw new XmlPullParserException("Malformed XML: Root tag was not terminated");
        }
        
        // Ensure that all apps in the list are initialized
        ListIterator<NvApp> i = appList.listIterator();
        while (i.hasNext()) {
            NvApp app = i.next();
            
            // Remove uninitialized apps
            if (!app.isInitialized()) {
                LimeLog.warning("GFE returned incomplete app: "+app.getAppId()+" "+app.getAppName());
                i.remove();
            }
        }
        
        return appList;
    }
    
    public String getAppListRaw() throws IOException {
        return openHttpConnectionToString(httpClientLongConnectTimeout, getHttpsUrl(true), "applist");
    }
    
    public LinkedList<NvApp> getAppList() throws HostHttpResponseException, IOException, XmlPullParserException {
        return getAppListByReader(new StringReader(getAppListRaw()));
    }

    String executePairingCommand(String additionalArguments, boolean enableReadTimeout) throws HostHttpResponseException, IOException {
        return openHttpConnectionToString(enableReadTimeout ? httpClientLongConnectTimeout : httpClientLongConnectNoReadTimeout,
                baseUrlHttp, "pair", "devicename=roth&updateState=1&" + additionalArguments);
    }

    String executePairingChallenge() throws HostHttpResponseException, IOException {
        return openHttpConnectionToString(httpClientLongConnectTimeout, getHttpsUrl(true),
                "pair", "devicename=roth&updateState=1&phrase=pairchallenge");
    }

    public void unpair() throws IOException {
        openHttpConnectionToString(httpClientLongConnectTimeout, baseUrlHttp, "unpair");
    }
    
    public InputStream getBoxArt(NvApp app) throws IOException {
        ResponseBody resp = openHttpConnection(httpClientLongConnectTimeout, getHttpsUrl(true), "appasset", "appid=" + app.getAppId() + "&AssetType=2&AssetIdx=0");
        return resp.byteStream();
    }
    
    public int getServerMajorVersion(String serverInfo) throws XmlPullParserException, IOException {
        return getServerAppVersionQuad(serverInfo)[0];
    }
    
    public int[] getServerAppVersionQuad(String serverInfo) throws XmlPullParserException, IOException {
        String serverVersion = getServerVersion(serverInfo);
        if (serverVersion == null) {
            throw new IllegalArgumentException("Missing server version field");
        }
        String[] serverVersionSplit = serverVersion.split("\\.");
        if (serverVersionSplit.length != 4) {
            throw new IllegalArgumentException("Malformed server version field: "+serverVersion);
        }
        int[] ret = new int[serverVersionSplit.length];
        for (int i = 0; i < ret.length; i++) {
            ret[i] = Integer.parseInt(serverVersionSplit[i]);
        }
        return ret;
    }

    final private static char[] hexArray = "0123456789ABCDEF".toCharArray();
    private static String bytesToHex(byte[] bytes) {
        char[] hexChars = new char[bytes.length * 2];
        for ( int j = 0; j < bytes.length; j++ ) {
            int v = bytes[j] & 0xFF;
            hexChars[j * 2] = hexArray[v >>> 4];
            hexChars[j * 2 + 1] = hexArray[v & 0x0F];
        }
        return new String(hexChars);
    }

    public boolean launchApp(ConnectionContext context, String verb, int appId, boolean enableHdr) throws IOException, XmlPullParserException {
        // Using an FPS value over 60 causes SOPS to default to 720p60,
        // so force it to 0 to ensure the correct resolution is set. We
        // used to use 60 here but that locked the frame rate to 60 FPS
        // on GFE 3.20.3.
        int fps = context.isNvidiaServerSoftware && context.streamConfig.getLaunchRefreshRate() > 60 ?
                0 : context.streamConfig.getLaunchRefreshRate();

        boolean enableSops = context.streamConfig.getSops();
        if (context.isNvidiaServerSoftware) {
            // Using an unsupported resolution (not 720p, 1080p, or 4K) causes
            // GFE to force SOPS to 720p60. This is fine for < 720p resolutions like
            // 360p or 480p, but it is not ideal for 1440p and other resolutions.
            // When we detect an unsupported resolution, disable SOPS unless it's under 720p.
            // FIXME: Detect support resolutions using the serverinfo response, not a hardcoded list
            if (context.negotiatedWidth * context.negotiatedHeight > 1280 * 720 &&
                    context.negotiatedWidth * context.negotiatedHeight != 1920 * 1080 &&
                    context.negotiatedWidth * context.negotiatedHeight != 3840 * 2160) {
                LimeLog.info("Disabling SOPS due to non-standard resolution: "+context.negotiatedWidth+"x"+context.negotiatedHeight);
                enableSops = false;
            }
        }

        String xmlStr = openHttpConnectionToString(sessionClient(httpClientLongConnectTimeout, verb), getHttpsUrl(true), verb,
            "appid=" + appId +
            "&mode=" + context.negotiatedWidth + "x" + context.negotiatedHeight + "x" + fps +
            "&additionalStates=1&sops=" + (enableSops ? 1 : 0) +
            "&rikey="+bytesToHex(context.riKey.getEncoded()) +
            "&rikeyid="+context.riKeyId +
            (!enableHdr ? "" : "&hdrMode=1&clientHdrCapVersion=0&clientHdrCapSupportedFlagsInUint32=0&clientHdrCapMetaDataId=NV_STATIC_METADATA_TYPE_1&clientHdrCapDisplayData=0x0x0x0x0x0x0x0x0x0x0") +
            "&localAudioPlayMode=" + (context.streamConfig.getPlayLocalAudio() ? 1 : 0) +
            "&surroundAudioInfo=" + context.streamConfig.getAudioConfiguration().getSurroundAudioInfo() +
            "&remoteControllersBitmap=" + context.streamConfig.getAttachedGamepadMask() +
            "&gcmap=" + context.streamConfig.getAttachedGamepadMask() +
            "&gcpersist="+(context.streamConfig.getPersistGamepadsAfterDisconnect() ? 1 : 0) +
             RazerUtils.getUrlParams(context.streamConfig)+
            MoonBridge.getLaunchUrlQueryParameters());
        if ((verb.equals("launch") && !getXmlString(xmlStr, "gamesession", true).equals("0") ||
                (verb.equals("resume") && !getXmlString(xmlStr, "resume", true).equals("0")))) {
            // sessionUrl0 will be missing for older GFE versions
            context.rtspSessionUrl = getXmlString(xmlStr, "sessionUrl0", false);
            return true;
        }
        else {
            return false;
        }
    }
    
    public boolean quitApp() throws IOException, XmlPullParserException {
        String xmlStr = openHttpConnectionToString(sessionClient(httpClientLongConnectTimeout, "cancel"), getHttpsUrl(true), "cancel");
        if (getXmlString(xmlStr, "cancel", true).equals("0")) {
            return false;
        }

        // Newer GFE versions will just return success even if quitting fails
        // if we're not the original requestor.
        if (getCurrentGame(getServerInfo(true)) != 0) {
            // Generate a synthetic GfeResponseException letting the caller know
            // that they can't kill someone else's stream.
            throw new HostHttpResponseException(599, "");
        }

        return true;
    }

    public static final class ClipboardBlobUploadResult {
        public final String id;
        public final long size;
        public final byte[] sha256;

        ClipboardBlobUploadResult(String id, long size, byte[] sha256) {
            this.id = id;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    static String formatRequestForVerboseLog(
            HttpUrl completeUrl,
            String path) {
        // Never log a query, even on failure. Launch and resume carry the stream key.
        String route = completeUrl.newBuilder().username("").password("")
                .query(null).fragment(null).build().toString();
        return "pair".equals(path) ? route + "?<pairing parameters redacted>" : route;
    }

    static String formatResponseForVerboseLog(
            String path,
            String responseBody) {
        if ("launch".equals(path) || "resume".equals(path)) {
            return "<session response redacted>";
        }
        if (!"pair".equals(path)) {
            return responseBody;
        }

        return "<pairing response redacted; " +
                responseBody.length() + " bytes>";
    }

    public ClipboardBlobUploadResult uploadClipboardBlob(String mime, File source,
                                                         long originId,
                                                         String idempotencyKey) throws IOException {
        if ((!"image/png".equals(mime) && !"text/plain".equals(mime)) ||
                source == null ||
                !source.isFile() ||
                source.length() <= 0 ||
                source.length() > 32L * 1024L * 1024L ||
                originId == 0 ||
                idempotencyKey == null ||
                !idempotencyKey.matches("[A-Za-z0-9._-]{1,128}")) {
            throw new IOException("Invalid clipboard blob file");
        }
        byte[] sourceSha256 = sha256File(source);

        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/v2/clipboard/blobs")
                .build();
        RequestBody body = RequestBody.create(source, MediaType.parse(mime));
        Request request = new Request.Builder()
                .url(url)
                .post(body)
                .header("X-Clipboard-Mime", mime)
                .header("X-Clipboard-Origin", Long.toUnsignedString(originId))
                .header("X-Clipboard-Idempotency-Key", idempotencyKey)
                .build();

        OkHttpClient client = httpClientLongConnectTimeout.newBuilder()
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
        try (Response response = OkHttpCalls.execute(
                withClientTls(client).newCall(request))) {
            if (!response.isSuccessful()) {
                throw new HostHttpResponseException(response.code(), response.message());
            }
            ResponseBody responseBody = response.body();
            if (responseBody == null) {
                throw new IOException("Clipboard blob upload returned no body");
            }

            try {
                JSONObject json = new JSONObject(
                        readUtf8ResponseBody(responseBody, 64 * 1024));
                String id = json.optString("id", "").trim();
                long size = json.optLong("size", -1);
                byte[] sha256 = decodeHex(json.optString("sha256", ""));
                if (!isCanonicalUuid(id) ||
                        size != source.length() ||
                        sha256.length != 32 ||
                        !MessageDigest.isEqual(sha256, sourceSha256)) {
                    throw new IOException("Malformed clipboard blob upload response");
                }
                return new ClipboardBlobUploadResult(id, size, sha256);
            } catch (JSONException e) {
                throw new IOException("Malformed clipboard blob upload response", e);
            }
        }
    }

    public File downloadClipboardBlob(String id, String expectedMime, long originId,
                                      long expectedSize,
                                      byte[] expectedSha256, File destination) throws IOException {
        if (!isCanonicalUuid(id) ||
                (!"image/png".equals(expectedMime) &&
                        !"text/plain".equals(expectedMime)) ||
                originId == 0 ||
                expectedSize <= 0 || expectedSize > 32L * 1024L * 1024L ||
                expectedSha256 == null || expectedSha256.length != 32 ||
                destination == null) {
            throw new IOException("Invalid clipboard blob reference");
        }

        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/v2/clipboard/blobs")
                .addPathSegment(id)
                .build();
        Request request = new Request.Builder()
                .url(url)
                .get()
                .header("X-Clipboard-Origin", Long.toUnsignedString(originId))
                .build();
        OkHttpClient client = httpClientLongConnectTimeout.newBuilder()
                .readTimeout(30, TimeUnit.SECONDS)
                .build();

        try (Response response = OkHttpCalls.execute(
                withClientTls(client).newCall(request))) {
            if (!response.isSuccessful()) {
                throw new HostHttpResponseException(response.code(), response.message());
            }
            ResponseBody responseBody = response.body();
            if (responseBody == null ||
                    (responseBody.contentLength() >= 0 && responseBody.contentLength() != expectedSize)) {
                throw new IOException("Clipboard blob size mismatch");
            }
            MediaType contentType = responseBody.contentType();
            byte[] responseSha256 = decodeHex(response.header("X-Clipboard-SHA256", ""));
            String responseMime = contentType == null ?
                    null :
                    contentType.type() + "/" + contentType.subtype();
            if (contentType == null ||
                    !expectedMime.equals(responseMime) ||
                    !MessageDigest.isEqual(responseSha256, expectedSha256)) {
                throw new IOException("Clipboard blob metadata mismatch");
            }

            MessageDigest digest;
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IOException("SHA-256 unavailable", e);
            }

            long total = 0;
            byte[] buffer = new byte[32 * 1024];
            try (InputStream input = responseBody.byteStream();
                 FileOutputStream output = new FileOutputStream(destination)) {
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > expectedSize) {
                        throw new IOException("Clipboard blob exceeds advertised size");
                    }
                    digest.update(buffer, 0, read);
                    output.write(buffer, 0, read);
                }
            } catch (IOException e) {
                destination.delete();
                throw e;
            }

            if (total != expectedSize ||
                    !MessageDigest.isEqual(digest.digest(), expectedSha256)) {
                destination.delete();
                throw new IOException("Clipboard blob integrity check failed");
            }
            return destination;
        }
    }

    public static final class ClipboardFileReference {
        public final String id;

        ClipboardFileReference(String id) {
            this.id = id;
        }
    }

    public ClipboardFileReference pullClipboardFiles(long originId)
            throws IOException {
        return pullClipboardFiles(originId, null);
    }

    public ClipboardFileReference pullClipboardFiles(
            long originId,
            CancellationSignal cancellationSignal) throws IOException {
        if (originId == 0) {
            throw new IOException("Clipboard session is unavailable");
        }

        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/v2/clipboard/files/pull")
                .build();
        Request request = new Request.Builder()
                .url(url)
                .post(RequestBody.create(new byte[0], null))
                .header("X-Clipboard-Origin", Long.toUnsignedString(originId))
                .build();
        OkHttpClient client = fileTransferClient;

        try (ClipboardHttpResponse clipboardResponse =
                     executeClipboardCall(
                             client, request, cancellationSignal)) {
            Response response = clipboardResponse.response;
            if (response.code() == 404) {
                throw new FileNotFoundException(
                        "Host clipboard does not contain files");
            }
            if (!response.isSuccessful()) {
                throw new HostHttpResponseException(
                        response.code(), response.message());
            }
            ResponseBody responseBody = response.body();
            if (responseBody == null) {
                throw new IOException(
                        "Clipboard file pull returned no body");
            }

            try {
                JSONObject json = new JSONObject(
                        readUtf8ResponseBody(responseBody, 64 * 1024));
                String id = json.optString("id", "").trim();
                if (!isCanonicalUuid(id)) {
                    throw new IOException(
                            "Malformed clipboard file pull response");
                }
                return new ClipboardFileReference(id);
            } catch (JSONException error) {
                throw new IOException(
                        "Malformed clipboard file pull response", error);
            }
        }
    }

    public byte[] downloadClipboardFileManifest(String id, long originId)
            throws IOException {
        return downloadClipboardFileManifest(id, originId, null);
    }

    public byte[] downloadClipboardFileManifest(
            String id,
            long originId,
            CancellationSignal cancellationSignal) throws IOException {
        if (!isCanonicalUuid(id) || originId == 0) {
            throw new IOException("Invalid clipboard file reference");
        }

        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/v2/clipboard/files")
                .addPathSegment(id)
                .addPathSegment("manifest")
                .build();
        Request request = new Request.Builder()
                .url(url)
                .get()
                .header("X-Clipboard-Origin", Long.toUnsignedString(originId))
                .build();
        OkHttpClient client = fileTransferClient;

        try (ClipboardHttpResponse clipboardResponse =
                     executeClipboardCall(
                             client, request, cancellationSignal)) {
            Response response = clipboardResponse.response;
            if (!response.isSuccessful()) {
                throw new HostHttpResponseException(response.code(), response.message());
            }
            ResponseBody responseBody = response.body();
            MediaType contentType = responseBody == null ? null : responseBody.contentType();
            byte[] responseSha256 = decodeHex(response.header("X-Clipboard-SHA256", ""));
            long contentLength = responseBody == null ? -1 :
                    responseBody.contentLength();
            if (responseBody == null ||
                    contentLength > FileManifest.MAX_MANIFEST_BYTES ||
                    contentType == null ||
                    !"application/vnd.moonlight.file-manifest".equals(
                            contentType.type() + "/" + contentType.subtype()) ||
                    responseSha256.length != 32) {
                throw new IOException("Clipboard file manifest metadata mismatch");
            }
            byte[] manifest = readResponseBodyBytes(responseBody,
                    FileManifest.MAX_MANIFEST_BYTES);
            if (manifest.length == 0 ||
                    (contentLength >= 0 &&
                     manifest.length != contentLength) ||
                    !MessageDigest.isEqual(
                        sha256(manifest),
                        responseSha256)) {
                throw new IOException("Clipboard file manifest integrity check failed");
            }
            return manifest;
        }
    }

    /** Streams one immutable manifest file; TLS authenticates the data and exact length detects truncation. */
    public void downloadClipboardFile(String id, long originId, int fileIndex, long size,
            OutputStream output, CancellationSignal cancellationSignal, LongConsumer progress) throws IOException {
        if (!isCanonicalUuid(id) || originId == 0 || fileIndex < 0 || size < 0) {
            throw new IOException("Invalid clipboard file request");
        }
        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/v2/clipboard/files").addPathSegment(id)
                .addPathSegment(Integer.toString(fileIndex)).addPathSegment("content").build();
        String etag = "\"" + id + ":" + fileIndex + "\"";
        Request request = new Request.Builder().url(url).get()
                .header("X-Clipboard-Origin", Long.toUnsignedString(originId))
                .header("If-Match", etag).header("Accept-Encoding", "identity").build();
        try (ClipboardHttpResponse result = executeClipboardCall(fileTransferClient, request, cancellationSignal)) {
            Response response = result.response;
            if (response.code() != 200) {
                throw new HostHttpResponseException(response.code(), response.message());
            }
            ResponseBody body = response.body();
            if (body == null || body.contentLength() != size ||
                    !etag.equals(response.header("ETag")) ||
                    !Long.toString(size).equals(response.header("X-Clipboard-File-Size")) ||
                    !"application/octet-stream".equals(response.header("Content-Type")) ||
                    response.header("Content-Encoding") != null) {
                throw new IOException("Clipboard file response metadata mismatch");
            }
            FileStreamCopy.copy(body.byteStream(), output, size,
                    () -> { if (cancellationSignal != null) { cancellationSignal.throwIfCanceled(); } },
                    progress);
        } catch (IOException error) {
            if (cancellationSignal != null) { cancellationSignal.throwIfCanceled(); }
            throw error;
        }
    }

    public void releaseClipboardFileSource(String id, long originId)
            throws IOException {
        if (!isCanonicalUuid(id) || originId == 0) {
            throw new IOException("Invalid clipboard file reference");
        }

        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/v2/clipboard/files")
                .addPathSegment(id)
                .addPathSegment("release")
                .build();
        Request request = new Request.Builder()
                .url(url)
                .post(RequestBody.create(new byte[0], null))
                .header("X-Clipboard-Origin", Long.toUnsignedString(originId))
                .build();

        try (Response response = OkHttpCalls.execute(
                withClientTls(
                        fileTransferClient).newCall(request))) {
            if (!response.isSuccessful() && response.code() != 404) {
                throw new HostHttpResponseException(
                        response.code(), response.message());
            }
        }
    }

    private ClipboardHttpResponse executeClipboardCall(
            OkHttpClient client,
            Request request,
            CancellationSignal cancellationSignal) throws IOException {
        Call call = withClientTls(client).newCall(request);
        if (cancellationSignal == null) {
            return new ClipboardHttpResponse(
                    OkHttpCalls.execute(call),
                    null);
        }

        cancellationSignal.throwIfCanceled();
        cancellationSignal.setOnCancelListener(call::cancel);
        try {
            cancellationSignal.throwIfCanceled();
            return new ClipboardHttpResponse(
                    OkHttpCalls.execute(call),
                    cancellationSignal);
        }
        catch (IOException error) {
            cancellationSignal.setOnCancelListener(null);
            cancellationSignal.throwIfCanceled();
            throw error;
        }
        catch (RuntimeException error) {
            cancellationSignal.setOnCancelListener(null);
            throw error;
        }
    }

    private static final class ClipboardHttpResponse
            implements AutoCloseable {
        final Response response;
        private final CancellationSignal cancellationSignal;

        ClipboardHttpResponse(
                Response response,
                CancellationSignal cancellationSignal) {
            this.response = response;
            this.cancellationSignal = cancellationSignal;
        }

        @Override
        public void close() {
            try {
                response.close();
            }
            finally {
                if (cancellationSignal != null) {
                    cancellationSignal.setOnCancelListener(null);
                }
            }
        }
    }

    public static final class DesktopFileUploadResult {
        public final String id;
        public final long manifestSize;
        public final byte[] manifestSha256;

        DesktopFileUploadResult(String id, long manifestSize,
                                byte[] manifestSha256) {
            this.id = id;
            this.manifestSize = manifestSize;
            this.manifestSha256 = manifestSha256;
        }
    }

    public DesktopFileUploadResult beginDesktopFileUpload(byte[] manifest,
                                                           String token,
                                                           String idempotencyKey)
            throws IOException {
        if (manifest == null || manifest.length == 0 ||
                manifest.length > FileManifest.MAX_MANIFEST_BYTES ||
                !isTransferToken(token) ||
                !isCanonicalUuid(idempotencyKey)) {
            throw new IOException("Invalid desktop file transfer request");
        }
        byte[] manifestSha256 = sha256(manifest);
        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/files/desktop")
                .build();
        Request request = new Request.Builder()
                .url(url)
                .post(RequestBody.create(
                        manifest,
                        MediaType.parse("application/vnd.moonlight.file-manifest")))
                .header("X-Moonlight-Transfer-Token", token)
                .header("X-Moonlight-Idempotency-Key", idempotencyKey)
                .build();
        // Reuse both the TLS session and TCP connection across desktop chunks.
        OkHttpClient client = fileTransferClient;

        try (Response response = OkHttpCalls.execute(
                withClientTls(client).newCall(request))) {
            if (!response.isSuccessful()) {
                throw new HostHttpResponseException(response.code(), response.message());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Desktop transfer returned no body");
            }
            try {
                JSONObject json = new JSONObject(readUtf8ResponseBody(body, 64 * 1024));
                String id = json.optString("id", "");
                long size = json.optLong("size", -1);
                byte[] digest = decodeHex(json.optString("sha256", ""));
                if (!isCanonicalUuid(id) || size != manifest.length ||
                        !MessageDigest.isEqual(digest, manifestSha256)) {
                    throw new IOException("Malformed desktop transfer response");
                }
                return new DesktopFileUploadResult(id, size, digest);
            } catch (JSONException error) {
                throw new IOException("Malformed desktop transfer response", error);
            }
        }
    }

    public void uploadDesktopFileChunk(String id, String token, int fileIndex,
                                       long offset, byte[] bytes)
            throws IOException {
        if (!isCanonicalUuid(id) || !isTransferToken(token) ||
                fileIndex < 0 || offset < 0 || bytes == null ||
                bytes.length == 0 || bytes.length > FileManifest.MAX_CHUNK_BYTES) {
            throw new IOException("Invalid desktop file chunk");
        }
        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/files/desktop")
                .addPathSegment(id)
                .addPathSegment(Integer.toString(fileIndex))
                .addQueryParameter("offset", Long.toString(offset))
                .build();
        Request request = new Request.Builder()
                .url(url)
                .put(RequestBody.create(
                        bytes, MediaType.parse("application/octet-stream")))
                .header("X-Moonlight-Transfer-Token", token)
                .header("X-Moonlight-Chunk-SHA256", encodeHex(sha256(bytes)))
                .build();
        // Reuse both the TLS session and TCP connection across desktop chunks.
        OkHttpClient client = fileTransferClient;
        try (Response response = OkHttpCalls.execute(
                withClientTls(client).newCall(request))) {
            if (!response.isSuccessful()) {
                throw new HostHttpResponseException(response.code(), response.message());
            }
        }
    }

    public void completeDesktopFileUpload(String id, String token)
            throws IOException {
        if (!isCanonicalUuid(id) || !isTransferToken(token)) {
            throw new IOException("Invalid desktop file transfer");
        }
        HttpUrl url = getHttpsUrl(true).newBuilder()
                .addPathSegments("api/files/desktop")
                .addPathSegment(id)
                .addPathSegment("complete")
                .build();
        Request request = new Request.Builder()
                .url(url)
                .post(RequestBody.create(new byte[0], null))
                .header("X-Moonlight-Transfer-Token", token)
                .build();
        // Reuse both the TLS session and TCP connection across desktop chunks.
        OkHttpClient client = fileTransferClient;
        try (Response response = OkHttpCalls.execute(
                withClientTls(client).newCall(request))) {
            if (!response.isSuccessful()) {
                throw new HostHttpResponseException(response.code(), response.message());
            }
        }
    }

    private static byte[] decodeHex(String value) {
        if (value == null || (value.length() & 1) != 0) {
            return new byte[0];
        }
        byte[] decoded = new byte[value.length() / 2];
        for (int i = 0; i < decoded.length; i++) {
            int high = Character.digit(value.charAt(i * 2), 16);
            int low = Character.digit(value.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) {
                return new byte[0];
            }
            decoded[i] = (byte)((high << 4) | low);
        }
        return decoded;
    }

    private static String encodeHex(byte[] value) {
        final char[] alphabet = "0123456789abcdef".toCharArray();
        char[] encoded = new char[value.length * 2];
        for (int index = 0; index < value.length; index++) {
            encoded[index * 2] = alphabet[(value[index] >>> 4) & 0xF];
            encoded[index * 2 + 1] = alphabet[value[index] & 0xF];
        }
        return new String(encoded);
    }

    private static boolean isTransferToken(String token) {
        if (token == null || token.length() != 64) {
            return false;
        }
        for (int index = 0; index < token.length(); index++) {
            char character = token.charAt(index);
            if ((character < '0' || character > '9') &&
                    (character < 'a' || character > 'f')) {
                return false;
            }
        }
        return true;
    }

    private static byte[] readResponseBodyBytes(ResponseBody responseBody,
                                                int maximumBytes) throws IOException {
        long contentLength = responseBody.contentLength();
        if (contentLength > maximumBytes) {
            throw new IOException("HTTP response exceeded the size limit");
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream(
                contentLength > 0 ? (int)Math.min(contentLength, 64 * 1024) : Math.min(maximumBytes, 4096));
        byte[] buffer = new byte[32 * 1024];
        int total = 0;
        try (InputStream input = responseBody.byteStream()) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > maximumBytes) {
                    throw new IOException("HTTP response exceeded the size limit");
                }
                output.write(buffer, 0, read);
            }
        }
        return output.toByteArray();
    }

    private static byte[] sha256(byte[] value) throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("SHA-256 unavailable", error);
        }
    }

    private static String readUtf8ResponseBody(ResponseBody responseBody,
                                               int maximumBytes) throws IOException {
        long contentLength = responseBody.contentLength();
        if (contentLength > maximumBytes) {
            throw new IOException("HTTP response exceeded the size limit");
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream(
                contentLength > 0 ? (int)Math.min(contentLength, 64 * 1024) : Math.min(maximumBytes, 4096));
        byte[] buffer = new byte[4096];
        int total = 0;
        try (InputStream input = responseBody.byteStream()) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > maximumBytes) {
                    throw new IOException("HTTP response exceeded the size limit");
                }
                output.write(buffer, 0, read);
            }
        }
        return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }

    private static byte[] sha256File(File source) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }

        byte[] buffer = new byte[32 * 1024];
        try (InputStream input = new FileInputStream(source)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return digest.digest();
    }

    private static boolean isCanonicalUuid(String value) {
        try {
            return value != null &&
                    UUID.fromString(value).toString().equals(value);
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

}
