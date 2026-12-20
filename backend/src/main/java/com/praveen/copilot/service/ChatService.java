package com.praveen.copilot.service;
import com.fasterxml.jackson.databind.*;
import com.praveen.copilot.model.*;
import com.praveen.copilot.repo.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
@Service
public class ChatService{
 private final Chunks chunks; private final EmbeddingService emb; private final Telemetry telemetry;
 @Value("${copilot.llm-base-url:}") String llmBase;
 @Value("${copilot.llm-api-key:}") String llmKey;
 @Value("${copilot.llm-model:}") String llmModel;
 @Value("${copilot.top-k:5}") int topK;
 public ChatService(Chunks c,EmbeddingService e,Telemetry t){chunks=c;emb=e;telemetry=t;}

 public record Citation(int index,String documentName,int pageNumber,int chunkIndex,double score,String snippet){}
 public record Result(String answer,String mode,List<Citation> citations,long latencyMs,int promptTokens,int completionTokens){}

 public record Scored(ChunkEntity chunk,double score){}
 public List<Scored> retrieve(String question,int k){
  double[] q=emb.embed(question); Set<String> qTokens=new HashSet<>(emb.tokens(question));
  List<Scored> scored=new ArrayList<>();
  for(ChunkEntity c:chunks.findAll()){
   double cos=emb.cosine(q,emb.decode(c.embedding));
   Set<String> ct=new HashSet<>(emb.tokens(c.text));
   long overlap=qTokens.stream().filter(ct::contains).count();
   double keyword=qTokens.isEmpty()?0:(double)overlap/qTokens.size();
   double score=0.7*cos+0.3*keyword;
   if(score>0.12) scored.add(new Scored(c,score));
  }
  scored.sort((a,b)->Double.compare(b.score(),a.score()));
  return scored.stream().limit(k).toList();
 }

 public Result ask(String question){
  long start=System.currentTimeMillis();
  List<Scored> hits=retrieve(question,topK);
  List<Citation> citations=new ArrayList<>();
  for(int i=0;i<hits.size();i++){ ChunkEntity c=hits.get(i).chunk();
   citations.add(new Citation(i+1,c.documentName,c.pageNumber,c.chunkIndex,Math.round(hits.get(i).score()*1000)/1000.0,
     c.text.length()>280?c.text.substring(0,280)+"…":c.text)); }
  String prompt=buildPrompt(question,hits);
  String answer=null; String mode="LOCAL_GROUNDED";
  if(llmBase!=null&&!llmBase.isBlank()&&llmKey!=null&&!llmKey.isBlank()&&llmModel!=null&&!llmModel.isBlank()){
   try{ answer=callLlm(prompt); mode="LLM"; }
   catch(Exception ex){ answer=null; mode="LOCAL_GROUNDED_LLM_FALLBACK"; } // LLM downtime -> grounded fallback
  }
  if(answer==null||answer.isBlank()) answer=extractiveAnswer(question,hits);
  long latency=System.currentTimeMillis()-start;
  int pt=estimateTokens(prompt), ct=estimateTokens(answer);
  telemetry.save(new TelemetryEntity("CHAT",latency,pt,ct,hits.size(),true,mode+": "+question));
  return new Result(answer,mode,citations,latency,pt,ct);
 }
 String buildPrompt(String q,List<Scored> hits){
  StringBuilder s=new StringBuilder("Answer only from the context. Cite sources as [1], [2]. If context is insufficient, say so.\n\nContext:\n");
  for(int i=0;i<hits.size();i++) s.append("[").append(i+1).append("] ").append(hits.get(i).chunk().documentName)
    .append(" p.").append(hits.get(i).chunk().pageNumber).append(": ").append(hits.get(i).chunk().text).append("\n");
  return s.append("\nQuestion: ").append(q).toString();
 }
 String extractiveAnswer(String question,List<Scored> hits){
  if(hits.isEmpty()) return "I could not find relevant content in the indexed documents for that question. Try uploading a related PDF or rephrasing with engineering keywords.";
  Set<String> qTokens=new HashSet<>(emb.tokens(question));
  List<String> lines=new ArrayList<>();
  for(int i=0;i<hits.size()&&lines.size()<5;i++){ if(hits.get(i).score()<0.15) continue;
   String best=null; int bestScore=-1;
   for(String sentence:hits.get(i).chunk().text.split("(?<=[.!?])\\s+")){
    Set<String> st=new HashSet<>(emb.tokens(sentence));
    int score=(int)qTokens.stream().filter(st::contains).count();
    if(score>bestScore){bestScore=score;best=sentence.trim();}
   }
   if(best!=null&&bestScore>0&&!lines.contains(best)) lines.add("• "+best+" ["+(i+1)+"]");
  }
  if(lines.isEmpty()) lines.add("• "+hits.get(0).chunk().text.substring(0,Math.min(300,hits.get(0).chunk().text.length()))+" [1]");
  return "Based on the indexed engineering documents:\n"+String.join("\n",lines);
 }
 String callLlm(String prompt) throws Exception{
  ObjectMapper mapper=new ObjectMapper();
  Map<String,Object> body=Map.of("model",llmModel,"temperature",0.2,
    "messages",List.of(Map.of("role","system","content","You are an engineering knowledge copilot. Answer only from context with citations."),
                       Map.of("role","user","content",prompt)));
  HttpRequest req=HttpRequest.newBuilder(URI.create(llmBase.replaceAll("/$","")+"/chat/completions"))
    .timeout(Duration.ofSeconds(25)).header("Content-Type","application/json")
    .header("Authorization","Bearer "+llmKey)
    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build();
  HttpResponse<String> res=HttpClient.newHttpClient().send(req,HttpResponse.BodyHandlers.ofString());
  if(res.statusCode()/100!=2) throw new IllegalStateException("LLM HTTP "+res.statusCode());
  JsonNode node=mapper.readTree(res.body());
  return node.path("choices").path(0).path("message").path("content").asText();
 }
 int estimateTokens(String s){ return Math.max(1,s.length()/4); }
 public boolean llmConfigured(){ return llmBase!=null&&!llmBase.isBlank()&&llmKey!=null&&!llmKey.isBlank()&&llmModel!=null&&!llmModel.isBlank(); }
 public String llmModel(){ return llmModel==null||llmModel.isBlank()?"(not configured — local grounded mode)":llmModel; }
 public int topK(){ return topK; }
}
