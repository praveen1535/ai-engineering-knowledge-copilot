package com.praveen.copilot.service;
import com.praveen.copilot.model.EvalEntity;
import com.praveen.copilot.repo.Evals;
import org.springframework.stereotype.Service;
import java.util.*;
@Service
public class EvalService{
 private final ChatService chat; private final Evals evals;
 public EvalService(ChatService c,Evals e){chat=c;evals=e;}
 public record Case(String question,String expectedDocument,String expectedKeyword){}
 public static final List<Case> CASES=List.of(
  new Case("How should Spring Boot REST APIs handle validation errors and status codes?","Spring Boot API Design Guide.pdf","400"),
  new Case("How do I check if PostgreSQL uses an index scan and avoid N+1 queries?","PostgreSQL Indexing and Query Tuning.pdf","EXPLAIN"),
  new Case("What is cache-aside in Redis and what TTL for catalogue data?","Redis Caching Strategy.pdf","TTL"),
  new Case("How does JWT authentication flow work with Spring Security?","JWT Security with Spring Security.pdf","Bearer"),
  new Case("How does GitHub Actions CI deploy to Render after tests pass?","Docker and GitHub Actions CI CD.pdf","Render"),
  new Case("How do WebSockets with STOMP broadcast updates without refresh?","WebSockets Real-Time Updates.pdf","STOMP"),
  new Case("What is the capital of France?","","") // failure/negative case: should retrieve weakly
 );
 public List<EvalEntity> run(){
  List<EvalEntity> out=new ArrayList<>();
  for(Case c:CASES){
   long start=System.currentTimeMillis();
   var hits=chat.retrieve(c.question(),5);
   var result=chat.ask(c.question());
   EvalEntity e=new EvalEntity(); e.question=c.question(); e.expectedDocument=c.expectedDocument();
   long relevant=hits.stream().filter(h->h.chunk().documentName.equals(c.expectedDocument())).count();
   e.retrievalHit=relevant>0;
   e.precisionProxy=hits.isEmpty()?0:Math.round((double)relevant/hits.size()*100)/100.0;
   boolean keyword=c.expectedKeyword().isBlank()||result.answer().toLowerCase(Locale.ROOT).contains(c.expectedKeyword().toLowerCase(Locale.ROOT))||result.citations().stream().anyMatch(x->x.snippet().toLowerCase(Locale.ROOT).contains(c.expectedKeyword().toLowerCase(Locale.ROOT)));
   e.citationCoverage=result.citations().isEmpty()?0:(keyword?1.0:0.5);
   e.latencyMs=System.currentTimeMillis()-start;
   e.failureCase=c.expectedDocument().isBlank()
     ? (hits.isEmpty()?"Negative case correctly retrieved nothing":"Negative case retrieved weak matches — answer must not hallucinate")
     : (!e.retrievalHit?"Expected document not in top-5":(!keyword?"Answer missing expected keyword "+c.expectedKeyword():""));
   out.add(evals.save(e));
  }
  return out;
 }
 public List<EvalEntity> latest(){ return evals.findTop100ByOrderByIdDesc(); }
}
