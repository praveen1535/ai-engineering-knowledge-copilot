package com.praveen.copilot;
import com.praveen.copilot.model.ChunkEntity;
import com.praveen.copilot.service.*;
import org.junit.jupiter.api.Test;
import java.util.List;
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

 private ChunkEntity chunk(EmbeddingService e,String doc,int page,String text){
  return new ChunkEntity(1L,doc,page,page,text,e.encode(e.embed(text)));
 }
 @Test void codeIntentRanksCodeChunkAboveProse(){
  var e=new EmbeddingService();
  var prose=chunk(e,"Rust_Book.pdf",2,"Rust is a friendly and approachable text intended to help you level up your knowledge and confidence as a programmer in general. We introduced several complex topics so you can recognise them in other peoples code and error messages.");
  var code=chunk(e,"Rust_Book.pdf",82,"Ownership example:\nfn main() {\n    let s1 = String::from(\"hello\");\n    let s2 = s1;\n    println!(\"{s2}\");\n}");
  var hits=ChatService.rank(List.of(prose,code),"Can you just paste the complex code in the rust book",5,e);
  assertFalse(hits.isEmpty());
  assertEquals(82,hits.get(0).chunk().pageNumber,"code chunk should rank first for code intent");
 }
 @Test void codeAnswerContainsFencedCodeBlock(){
  var e=new EmbeddingService();
  var chat=new ChatService(null,e,null);
  var code=chunk(e,"Rust_Book.pdf",82,"Ownership example:\nfn main() {\n    let s1 = String::from(\"hello\");\n    println!(\"{s1}\");\n}");
  String answer=chat.extractiveAnswer("show ownership code example",
    List.of(new ChatService.Scored(code,0.8)));
  assertTrue(answer.contains("```"),"answer should fence code: "+answer);
  assertTrue(answer.contains("fn main()"),"answer should include the code: "+answer);
  assertTrue(answer.contains("[1]"),"answer should cite source: "+answer);
 }
 @Test void normalAnswerPicksRelevantSentenceWithCitation(){
  var e=new EmbeddingService();
  var chat=new ChatService(null,e,null);
  var c=chunk(e,"Redis.pdf",1,"Redis is an in-memory store. Cache-aside means the application checks Redis first and loads from the database on a miss, then stores the value with a TTL. Unrelated closing remark about deployment.");
  String answer=chat.extractiveAnswer("How does Redis cache-aside work?",
    List.of(new ChatService.Scored(c,0.7)));
  assertTrue(answer.contains("Cache-aside"),answer);
  assertTrue(answer.contains("[1]"),answer);
 }
}
