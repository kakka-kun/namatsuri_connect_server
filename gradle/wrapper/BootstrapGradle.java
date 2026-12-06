import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class BootstrapGradle {
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: BootstrapGradle <url> <destDir>");
            System.exit(1);
        }

        String url = args[0];
        Path destDir = Path.of(args[1]).toAbsolutePath().normalize();
        Files.createDirectories(destDir);
        Path zipPath = destDir.resolve("gradle-dist.zip");

        System.out.println("Downloading " + url + " ...");
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .connectTimeout(Duration.ofSeconds(30))
                .build();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMinutes(5))
                .GET()
                .build();

        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            System.err.println("Download failed with HTTP status: " + response.statusCode());
            System.exit(1);
        }

        try (InputStream in = response.body();
             OutputStream out = Files.newOutputStream(zipPath)) {
            byte[] buffer = new byte[65536];
            long total = 0;
            long lastPrintedMb = -1;
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                total += read;
                long mb = total / (1024L * 1024L);
                if (mb > 0 && mb % 20 == 0 && mb != lastPrintedMb) {
                    lastPrintedMb = mb;
                    System.out.println("  Downloaded " + mb + " MB...");
                }
            }
        }

        System.out.println("Extracting to " + destDir + " ...");
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipPath))) {
            byte[] buffer = new byte[65536];
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                Path outPath = destDir.resolve(entry.getName()).normalize();
                if (!outPath.startsWith(destDir)) {
                    throw new IOException("Blocked unsafe zip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(outPath);
                } else {
                    Path parent = outPath.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    try (OutputStream out = Files.newOutputStream(outPath)) {
                        int read;
                        while ((read = zis.read(buffer)) != -1) {
                            out.write(buffer, 0, read);
                        }
                    }
                }
                zis.closeEntry();
            }
        } finally {
            Files.deleteIfExists(zipPath);
        }

        System.out.println("Gradle bootstrap complete.");
    }
}
