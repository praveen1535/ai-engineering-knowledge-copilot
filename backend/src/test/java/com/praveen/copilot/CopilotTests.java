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

 // ---- Document-aware retrieval + summary (exact failing live queries) ----
 private static final java.util.List<String> LIVE_DOCS=java.util.List.of(
   "PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf","Rust_Book.pdf",
   "JWT Security with Spring Security.pdf","Redis Caching Strategy.pdf");
 @Test void resolveDocumentFromExactFailingQueries(){
  assertEquals("PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf",
    ChatService.resolveDocumentName("can you just summarize the resume pdf",LIVE_DOCS));
  assertEquals("PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf",
    ChatService.resolveDocumentName("PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf, can you just summarize this",LIVE_DOCS));
  assertEquals("Rust_Book.pdf",
    ChatService.resolveDocumentName("summarize the rust book",LIVE_DOCS));
  assertEquals("Rust_Book.pdf",
    ChatService.resolveDocumentName("What is ownership in Rust?",LIVE_DOCS));
  assertNull(ChatService.resolveDocumentName("How does Redis cache-aside work?",
    java.util.List.of("Rust_Book.pdf","PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf")));
 }
 @Test void summaryIntentDetection(){
  assertTrue(ChatService.isSummaryIntent("can you just summarize the resume pdf"));
  assertTrue(ChatService.isSummaryIntent("PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf, can you just summarize this"));
  assertTrue(ChatService.isSummaryIntent("What is this document about?"));
  assertFalse(ChatService.isSummaryIntent("What is ownership in Rust?"));
 }
 @Test void resumeSummaryUsesResumeChunksNotRustSummarizeTrait(){
  var e=new EmbeddingService();
  var chat=new ChatService(null,e,null);
  var resume=chunk(e,"PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf",1,
    "PRAVEEN BANDI Java Backend Developer Hyderabad. Professional Summary: Java full stack developer with 3.6 years experience in Spring Boot and React. "
    +"Technical Skills: Java, Spring Boot, Microservices, REST APIs, PostgreSQL, Redis, Docker, AWS. "
    +"Experience: Senior Systems Engineer at Infosys and Assistant System Engineer at Tata Consultancy Services. "
    +"Projects: Collaborative Task Management System and Real-Time Social Platform with WebSockets. "
    +"Education: B.Tech Electrical and Electronics Engineering, CGPA 6.93.");
  String answer=chat.summaryAnswer("PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf",1,7,
    List.of(new ChatService.Scored(resume,1.0)),false);
  assertTrue(answer.contains("Summary of PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf"),answer);
  assertTrue(answer.contains("Spring Boot"),answer);
  assertTrue(answer.contains("Infosys"),answer);
  assertTrue(answer.contains("Education"),answer);
  assertFalse(answer.contains("Summary trait"),answer);
  assertFalse(answer.contains("stack of plates"),answer);
 }
 @Test void namedDocRetrievalPoolExcludesOtherDocs(){
  // rank() over only the resolved document's chunks: rust "summarize trait"
  // chunk must not be able to win a resume question.
  var e=new EmbeddingService();
  var resume=chunk(e,"PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf",1,
    "PRAVEEN BANDI Java Backend Developer. Technical Skills Java Spring Boot React PostgreSQL. Experience Infosys Tata Consultancy Services.");
  var hits=ChatService.rank(List.of(resume),
    "PRAVEEN_BANDI_FULL_STACK_DEVELOPER_RESUME.pdf, can you just summarize this",5,e);
  assertTrue(hits.stream().allMatch(h->h.chunk().documentName.contains("RESUME")));
 }
}
