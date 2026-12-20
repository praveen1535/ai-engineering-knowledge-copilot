package com.praveen.copilot;
import com.praveen.copilot.service.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CopilotTests{
 @Test void embeddingIsNormalizedAndSimilarTextScoresHigher(){
  var e=new EmbeddingService();
  double[] a=e.embed("Redis cache TTL catalogue latency");
  double norm=0; for(double x:a)norm+=x*x;
  assertEquals(1.0,Math.sqrt(norm),0.01);
  assertTrue(e.cosine(a,e.embed("Redis caching reduces latency"))>e.cosine(a,e.embed("JWT Bearer token security")));
 }
 @Test void chunkingSeedDocsPresent(){ assertEquals(6,SeedService.SEED.size()); }
}
