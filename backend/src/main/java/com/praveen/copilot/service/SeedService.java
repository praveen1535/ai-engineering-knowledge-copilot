package com.praveen.copilot.service;
import com.praveen.copilot.model.DocumentEntity;
import com.praveen.copilot.repo.Documents;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;
/** Seeds a fixed engineering doc set so the demo + evaluation work immediately. */
@Component
public class SeedService implements CommandLineRunner{
 private final Documents docs; private final DocumentService service;
 public SeedService(Documents d,DocumentService s){docs=d;service=s;}
 public static final Map<String,List<String>> SEED=Map.of(
  "Spring Boot API Design Guide.pdf",List.of(
   "REST API design in Spring Boot: use resource nouns, correct HTTP methods and status codes. Return 201 for creation, 400 for validation errors, 404 for missing resources and 409 for conflicts. Validate request DTOs with Bean Validation annotations such as @NotBlank and @Size, and handle errors centrally with @RestControllerAdvice so clients receive a consistent error body with timestamp, status and message.",
   "Pagination and filtering: list endpoints should accept page and size parameters and return total counts, preventing unbounded result sets. Version APIs under /api/v1 when breaking changes are expected. Document endpoints with Swagger/OpenAPI so frontend and QA teams can test contracts early."),
  "PostgreSQL Indexing and Query Tuning.pdf",List.of(
   "PostgreSQL indexes speed up reads but slow down writes. Create B-tree indexes on columns used in WHERE, JOIN and ORDER BY clauses. Use EXPLAIN ANALYZE to check whether a query uses an index scan or a sequential scan, and look for high row estimates or expensive sorts. Composite indexes help when queries filter on multiple columns together, with the most selective column first.",
   "Avoid N+1 queries in JPA by using fetch joins or entity graphs for associations loaded in loops. Connection pooling with HikariCP limits database connections; pool size should match database capacity, not thread count. Vacuum and analyze keep planner statistics fresh after large updates."),
  "Redis Caching Strategy.pdf",List.of(
   "Redis caching reduces database load for hot, read-heavy data such as product catalogues. Use cache-aside: check Redis first, on a miss read PostgreSQL, then store the result with a TTL. Choose TTLs by data freshness needs, for example 5 minutes for catalogue data and 30 seconds for volatile prices. Invalidate or update cache entries when the underlying data changes to avoid stale reads.",
   "Measure cache hit ratio and API latency before and after caching. In one catalogue service, Redis caching plus SQL index tuning reduced average API response time from 180ms to 80ms under double traffic. Protect against cache stampede with request coalescing or staggered TTLs for popular keys."),
  "JWT Security with Spring Security.pdf",List.of(
   "JWT authentication flow: the client sends credentials to a login endpoint, the server verifies them and returns a signed JWT containing subject, roles and expiry. The client sends the token as an Authorization Bearer header. A Spring Security filter validates the signature and expiry on every request and populates the SecurityContext for role-based access control.",
   "Keep access tokens short-lived, store secrets in environment variables, never in code, and hash passwords with BCrypt. Authorization checks belong on the server for every endpoint; hiding buttons in the frontend is not security."),
  "Docker and GitHub Actions CI CD.pdf",List.of(
   "A Dockerfile defines a reproducible image: build stage compiles the application, runtime stage copies only the artifact and runs as a non-root user where possible. Multi-stage builds keep images small. Docker Compose runs frontend, backend and PostgreSQL together locally with environment variables for configuration.",
   "GitHub Actions CI runs on every push: checkout, set up Java and Node, build, run tests, and build the Docker image. Deployment to Render happens only after CI passes, using the same image that was tested. Health check endpoints let the platform verify the service is ready before routing traffic."),
  "WebSockets Real-Time Updates.pdf",List.of(
   "WebSockets provide full-duplex communication over a single connection, unlike HTTP request-response. With STOMP over WebSockets in Spring Boot, clients subscribe to topics such as /topic/project-updates and the server broadcasts task changes so other tabs update instantly without refreshing. Heartbeats detect dead connections.",
   "Use REST for commands and queries, and WebSockets for server-pushed events. Persist messages in PostgreSQL before broadcasting so history survives reconnects, and authenticate the WebSocket handshake with the same JWT used by REST APIs.")
 );
 public void run(String... args){
  SEED.forEach((name,pages)->{
   if(!docs.existsByName(name)){
    DocumentEntity d=new DocumentEntity(name,"SEED"); d.sizeBytes=pages.stream().mapToLong(String::length).sum();
    d=docs.save(d); service.index(d,pages);
   }
  });
 }
}
