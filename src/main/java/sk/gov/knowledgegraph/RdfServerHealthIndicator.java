package sk.gov.knowledgegraph;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Health indikátor pre /actuator/health - overí dostupnosť RDF4J servera (database.url).
 * Používa ho HEALTHCHECK v Dockerfile.
 */
@Component("rdfServer")
public class RdfServerHealthIndicator implements HealthIndicator {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final String dbUrl;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public RdfServerHealthIndicator(@Value("${database.url}") String dbUrl) {
        this.dbUrl = dbUrl;
    }


    @Override
    public Health health() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(dbUrl + "/protocol")).timeout(TIMEOUT).GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return Health.up().withDetail("url", dbUrl).withDetail("protocol", response.body().trim()).build();
            }
            return Health.down().withDetail("url", dbUrl).withDetail("status", response.statusCode()).build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Health.down(e).withDetail("url", dbUrl).build();
        } catch (Exception e) {
            return Health.down(e).withDetail("url", dbUrl).build();
        }
    }
}
