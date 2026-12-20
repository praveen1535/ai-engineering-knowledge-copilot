package com.praveen.copilot.service;
import com.fasterxml.jackson.databind.*;
import com.praveen.copilot.model.*;
import com.praveen.copilot.repo.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.regex.*;
@Service
public class ChatService{
 private final Chunks chunks; private final EmbeddingService emb; private final Telemetry telemetry; private final Documents documents;
 @Value("${copilot.llm-base-url:}") String llmBase;
 @Value("${copilot.llm-api-key:}") String llmKey;
 @Value("${copilot.llm-model:}") String llmModel;
 @Value("${copilot.top-k:5}") int topK;
 @Autowired public ChatService(Chunks c,EmbeddingService e,Telemetry t,Documents d){chunks=c;emb=e;telemetry=t;documents=d;}
 public ChatService(Chunks c,EmbeddingService e,Telemetry t){this(c,e,t,null);}

 public record Citation(int index,String documentName,int pageNumber,int chunkIndex,double score,String snippet){}
 public record Result(String answer,String mode,List<Citation> citations,long latencyMs,int promptTokens,int completionTokens){}
 public record Scored(ChunkEntity chunk,double score){}

 // ---- Query understanding -------------------------------------------------
 // Words that signal "show me code" rather than a topic.
 static final Set<String> CODE_WORDS=Set.of("code","example","examples","snippet","snippets","paste","program","programme","implement","implementation","syntax","listing","sample");
 // Filler words that carry no topic (on top of EmbeddingService stopwords).
 static final Set<String> FILLER=Set.of("just","please","show","give","tell","explain","complex","book","pdf","document","documents","doc","docs","file","chapter","section","me","some","any","the","a","an","in","from","of","about","write","get","find","summarize","summarise","summarized","summary","overview","tldr","resume","cv","this","that","it","its");
 public record QueryAnalysis(boolean codeIntent,List<String> topicTokens,String topicText){}
 QueryAnalysis analyse(String question){
  List<String> raw=emb.tokens(question==null?"":question);
  boolean code=raw.stream().anyMatch(CODE_WORDS::contains);
  List<String> topic=new ArrayList<>();
  for(String t:raw) if(!CODE_WORDS.contains(t)&&!FILLER.contains(t)&&!topic.contains(t)) topic.add(t);
  return new QueryAnalysis(code,topic,String.join(" ",topic));
 }

 // ---- Document-aware retrieval ---------------------------------------------
 // Generic filename words that do not identify a document on their own.
 static final Set<String> NAME_GENERIC=Set.of("pdf","book","document","documents","doc","docs","file","the","a","an","guide","notes","full","stack");
 static List<String> nameTokens(String name){
  List<String> out=new ArrayList<>();
  for(String t:(name==null?"":name).toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
   if(t.length()>1&&!out.contains(t)) out.add(t);
  return out;
 }
 static String normName(String s){ return String.join(" ",nameTokens(s)); }
 /**
  * Resolve which document a question refers to, by filename or distinctive
  * name tokens ("the resume pdf", "rust book", full filename). Returns null
  * when no document is clearly named. A token only identifies a document if
  * it is distinctive (appears in exactly one document name), unless two or
  * more name tokens match.
  */
 public static String resolveDocumentName(String question,Collection<String> docNames){
  if(question==null||docNames==null||docNames.isEmpty()) return null;
  String q=" "+normName(question)+" ";
  Set<String> qTokens=new HashSet<>(nameTokens(question));
  // Exact / near-exact filename mention wins outright.
  for(String name:docNames){
   String n=normName(name);
   if(!n.isBlank()&&q.contains(" "+n+" ")) return name;
   String noExt=n.replaceAll(" pdf$","");
   if(noExt.length()>8&&q.contains(" "+noExt+" ")) return name;
  }
  // Count in how many document names each token appears.
  Map<String,Integer> tokenDocCount=new HashMap<>();
  Map<String,List<String>> perDoc=new LinkedHashMap<>();
  for(String name:docNames){
   List<String> toks=nameTokens(name); perDoc.put(name,toks);
   for(String t:new HashSet<>(toks)) tokenDocCount.merge(t,1,Integer::sum);
  }
  String best=null; int bestScore=0;
  for(var e:perDoc.entrySet()){
   int score=0;
   for(String t:e.getValue()){
    if(!qTokens.contains(t)||NAME_GENERIC.contains(t)) continue;
    // "resume"/"cv" in the question identifying a resume document, etc.
    if(tokenDocCount.getOrDefault(t,0)==1) score+=2; else score+=1;
   }
   // Question says resume/cv and this document is a resume.
   if((qTokens.contains("resume")||qTokens.contains("cv"))&&e.getValue().contains("resume")) score+=4;
   if(score>bestScore){bestScore=score;best=e.getKey();}
  }
  return bestScore>=2?best:null;
 }
 static final Pattern SUMMARY_INTENT=Pattern.compile(
  "(?i)\\b(summari[sz]e|summarised|summarized|summary|overview|tldr|tl;dr|brief me|key points|main points)\\b"
  +"|what is (this|that|the) (document|pdf|doc|file|book) about"
  +"|what does (this|that|the) (document|pdf|doc|file) (say|cover|contain)");
 public static boolean isSummaryIntent(String question){
  return question!=null&&SUMMARY_INTENT.matcher(question).find();
 }
 DocumentEntity resolveTarget(String question){
  if(documents==null) return null;
  List<DocumentEntity> all=documents.findAllByOrderByIdDesc();
  String name=resolveDocumentName(question,all.stream().map(d->d.name).toList());
  if(name==null) return null;
  return all.stream().filter(d->d.name.equals(name)).findFirst().orElse(null);
 }
 DocumentEntity latestUpload(){
  if(documents==null) return null;
  List<DocumentEntity> all=documents.findAllByOrderByIdDesc();
  return all.stream().filter(d->"UPLOAD".equals(d.source)&&"READY".equals(d.status)).findFirst()
    .orElse(all.stream().filter(d->"READY".equals(d.status)).findFirst().orElse(null));
 }
 /** Sample chunks evenly across a document so a summary covers the whole file. */
 static List<ChunkEntity> sampleChunks(List<ChunkEntity> docChunks,int max){
  List<ChunkEntity> sorted=new ArrayList<>(docChunks);
  sorted.sort(Comparator.comparingInt(c->c.chunkIndex));
  if(sorted.size()<=max) return sorted;
  List<ChunkEntity> out=new ArrayList<>();
  for(int i=0;i<max;i++){
   ChunkEntity c=sorted.get((int)Math.round((double)i*(sorted.size()-1)/(max-1)));
   if(!out.contains(c)) out.add(c);
  }
  return out;
 }

 // ---- Code detection --------------------------------------------------------
 static final Pattern CODE_LINE=Pattern.compile(
  "^\\s*(fn\\s+\\w+|let\\s+(mut\\s+)?\\w+|impl\\b|struct\\s+\\w+|enum\\s+\\w+|match\\s+\\S+|pub\\s+(fn|struct|enum|trait)|use\\s+\\w+::|println!|print!|public\\s+(class|static|void|int|String)|private\\s+\\w+|protected\\s+\\w+|@\\w+|SELECT\\b|INSERT\\b|UPDATE\\b|CREATE\\s+TABLE|import\\s+[\\w.]+;|package\\s+[\\w.]+;|function\\s+\\w+|const\\s+\\w+\\s*=|=>|\\}\\s*$|\\{\\s*$|.*[;{}]\\s*$|.*::\\w+.*|.*->\\s*\\w+.*|.*\\w+\\([^)]*\\)\\s*\\{?\\s*$)");
 static boolean isCodeLine(String line){
  String s=line.trim();
  if(s.length()<3||s.length()>220) return false;
  // Prose sentences usually end with '.' and contain many plain words.
  long words=s.split("\\s+").length;
  if(s.endsWith(".")&&words>8&&!s.contains("::")&&!s.contains("()")) return false;
  return CODE_LINE.matcher(s).matches();
 }
 /** 0..1 — how code-heavy a chunk is. */
 static double codeScore(String text){
  if(text==null||text.isBlank()) return 0;
  String[] lines=text.split("\\R");
  int code=0,total=0;
  for(String l:lines){ if(l.isBlank())continue; total++; if(isCodeLine(l))code++; }
  if(total==0) return 0;
  double ratio=(double)code/total;
  // A chunk with several code lines is a code chunk even if prose surrounds it.
  return Math.min(1.0,ratio*1.6+(code>=4?0.25:code>=2?0.12:0));
 }
 /** Extract contiguous code-like line blocks (flattened PDF code included). */
 static List<String> extractCodeBlocks(String text,int maxBlocks){
  List<String> blocks=new ArrayList<>(); List<String> cur=new ArrayList<>();
  for(String line:(text==null?"":text).split("\\R")){
   if(isCodeLine(line)){ cur.add(line.stripTrailing()); }
   else { if(cur.size()>=2)blocks.add(String.join("\n",cur)); cur=new ArrayList<>(); }
   if(blocks.size()>=maxBlocks) return blocks;
  }
  if(cur.size()>=2&&blocks.size()<maxBlocks) blocks.add(String.join("\n",cur));
  // Single strong line fallback (e.g. one println! / fn signature).
  if(blocks.isEmpty()) for(String line:(text==null?"":text).split("\\R"))
   if(isCodeLine(line)&&line.trim().length()>12){ blocks.add(line.trim()); break; }
  return blocks;
 }

 // ---- Retrieval + reranking -------------------------------------------------
 public List<Scored> retrieve(String question,int k){
  DocumentEntity target=resolveTarget(question);
  List<ChunkEntity> pool=target!=null?chunks.findByDocumentId(target.id):chunks.findAll();
  return rank(pool,question,k,emb);
 }
 public static List<Scored> rank(List<ChunkEntity> all,String question,int k,EmbeddingService emb){
  QueryAnalysis qa=new ChatService(null,emb,null).analyse(question);
  String embedText=qa.topicText().isBlank()?question:qa.topicText();
  double[] q=emb.embed(embedText);
  Set<String> qTokens=new HashSet<>(qa.topicTokens());
  String phrase=qa.topicText().toLowerCase(Locale.ROOT);
  List<Scored> scored=new ArrayList<>();
  for(ChunkEntity c:all){
   double cos=emb.cosine(q,emb.decode(c.embedding));
   Set<String> ct=new HashSet<>(emb.tokens(c.text));
   long overlap=qTokens.stream().filter(ct::contains).count();
   double keyword=qTokens.isEmpty()?0:(double)overlap/qTokens.size();
   double phraseBonus=(!phrase.isBlank()&&phrase.contains(" ")&&c.text.toLowerCase(Locale.ROOT).contains(phrase))?0.12:0;
   double score;
   if(qa.codeIntent()){
    double cs=codeScore(c.text);
    // Topic still matters, but a code question must surface code, not intro prose.
    score=qTokens.isEmpty()
      ? 0.25*cos+0.75*cs
      : 0.35*cos+0.30*keyword+0.45*cs;
    if(cs<0.08) score-=0.18; // penalise pure prose for code intent
   }else{
    score=0.65*cos+0.35*keyword;
   }
   score+=phraseBonus;
   if(score>0.12) scored.add(new Scored(c,score));
  }
  scored.sort((a,b)->Double.compare(b.score(),a.score()));
  // Greedy select: dedupe near-identical chunks, prefer diverse pages.
  List<Scored> out=new ArrayList<>(); Set<String> seenPages=new HashSet<>();
  for(Scored s:scored){
   if(out.size()>=k) break;
   boolean dup=false;
   for(Scored o:out) if(jaccard(emb,s.chunk().text,o.chunk().text)>0.85){dup=true;break;}
   if(dup) continue;
   String page=s.chunk().documentName+"#"+s.chunk().pageNumber;
   double adjusted=s.score()-(seenPages.contains(page)?0.04:0);
   seenPages.add(page);
   out.add(new Scored(s.chunk(),adjusted));
  }
  out.sort((a,b)->Double.compare(b.score(),a.score()));
  return out;
 }
 static double jaccard(EmbeddingService emb,String a,String b){
  Set<String> x=new HashSet<>(emb.tokens(a)),y=new HashSet<>(emb.tokens(b));
  if(x.isEmpty()||y.isEmpty()) return 0;
  long inter=x.stream().filter(y::contains).count();
  return (double)inter/(x.size()+y.size()-inter);
 }

 public Result ask(String question){
  long start=System.currentTimeMillis();
  if(isSummaryIntent(question)) return summarize(question,start);
  List<Scored> hits=retrieve(question,topK);
  List<Citation> citations=new ArrayList<>();
  for(int i=0;i<hits.size();i++){ ChunkEntity c=hits.get(i).chunk();
   citations.add(new Citation(i+1,c.documentName,c.pageNumber,c.chunkIndex,Math.round(hits.get(i).score()*1000)/1000.0,
     c.text.length()>280?c.text.substring(0,280)+"…":c.text)); }
  String prompt=buildPrompt(question,hits);
  String answer=null; String mode="LOCAL_GROUNDED";
  if(llmConfigured()){
   try{ answer=callLlm(prompt); mode="LLM"; }
   catch(Exception ex){ answer=null; mode="LOCAL_GROUNDED_LLM_FALLBACK"; }
  }
  if(answer==null||answer.isBlank()) answer=extractiveAnswer(question,hits);
  long latency=System.currentTimeMillis()-start;
  int pt=estimateTokens(prompt), ct=estimateTokens(answer);
  telemetry.save(new TelemetryEntity("CHAT",latency,pt,ct,hits.size(),true,mode+": "+question));
  return new Result(answer,mode,citations,latency,pt,ct);
 }
 /** Summary of one document only — never mixes in other documents. */
 Result summarize(String question,long start){
  DocumentEntity target=resolveTarget(question);
  boolean assumed=false;
  if(target==null){ target=latestUpload(); assumed=target!=null; }
  if(target==null){
   String answer="I could not find a document to summarise. Upload a PDF in Documents first, then ask e.g. \"summarize the resume pdf\".";
   telemetry.save(new TelemetryEntity("CHAT",System.currentTimeMillis()-start,estimateTokens(question),estimateTokens(answer),0,true,"LOCAL_GROUNDED_SUMMARY: "+question));
   return new Result(answer,"LOCAL_GROUNDED",List.of(),System.currentTimeMillis()-start,estimateTokens(question),estimateTokens(answer));
  }
  List<ChunkEntity> sampled=sampleChunks(chunks.findByDocumentId(target.id),8);
  List<Scored> hits=new ArrayList<>();
  for(ChunkEntity c:sampled) hits.add(new Scored(c,1.0));
  List<Citation> citations=new ArrayList<>();
  for(int i=0;i<hits.size();i++){ ChunkEntity c=hits.get(i).chunk();
   citations.add(new Citation(i+1,c.documentName,c.pageNumber,c.chunkIndex,1.0,
     c.text.length()>280?c.text.substring(0,280)+"…":c.text)); }
  String prompt=buildPrompt("Summarise the document "+target.name+" in a structured way with citations.",hits);
  String answer=null; String mode="LOCAL_GROUNDED";
  if(llmConfigured()){
   try{ answer=callLlm(prompt); mode="LLM"; }
   catch(Exception ex){ answer=null; mode="LOCAL_GROUNDED_LLM_FALLBACK"; }
  }
  if(answer==null||answer.isBlank()) answer=summaryAnswer(target.name,target.pageCount,target.chunkCount,hits,assumed);
  long latency=System.currentTimeMillis()-start;
  int pt=estimateTokens(prompt), ct=estimateTokens(answer);
  telemetry.save(new TelemetryEntity("CHAT",latency,pt,ct,hits.size(),true,mode+"_SUMMARY: "+question));
  return new Result(answer,mode,citations,latency,pt,ct);
 }
 /** Structured extractive summary from sampled chunks of a single document. */
 public String summaryAnswer(String docName,int pageCount,int chunkCount,List<Scored> hits,boolean assumedLatest){
  StringBuilder out=new StringBuilder();
  out.append("Summary of ").append(docName);
  if(pageCount>0) out.append(" (").append(pageCount).append(pageCount==1?" page":" pages")
    .append(", ").append(chunkCount).append(" indexed chunks)");
  out.append(":\n");
  if(assumedLatest) out.append("(You didn't name a document, so this is your most recently uploaded one. Name a file to summarise a different document.)\n");
  if(hits.isEmpty()){ out.append("No indexed text was found in this document yet."); return out.toString(); }
  String allText=String.join(" ",hits.stream().map(h->h.chunk().text).toList());
  boolean resume=docName.toLowerCase(Locale.ROOT).contains("resume")
    || Pattern.compile("(?i)\\b(experience|education|technical skills)\\b").matcher(allText).find()
       && Pattern.compile("(?i)\\b(developer|engineer)\\b").matcher(allText).find();
  if(resume){
   // Header: first chunk opening usually holds name + role + contact.
   String head=hits.get(0).chunk().text.replaceAll("\\s+"," ").trim();
   out.append("\n• Candidate: ").append(head.substring(0,Math.min(220,head.length()))).append(" [1]");
   String[][] sections={
    {"Summary","professional summary|summary|profile|objective"},
    {"Skills","technical skills|skills|core competencies|technologies"},
    {"Experience","experience|employment|work history"},
    {"Projects","projects|project"},
    {"Education","education|b\\.tech|bachelor|degree|university|college"},
    {"Certifications","certifications|certification|achievements"}};
   for(String[] sec:sections){
    String found=sectionSnippet(hits,sec[1]);
    if(found!=null) out.append("\n• ").append(sec[0]).append(": ").append(found);
   }
   return out.toString();
  }
  // Generic document: one representative point per sampled chunk, in order.
  Set<String> seen=new HashSet<>(); int points=0;
  for(int i=0;i<hits.size()&&points<6;i++){
   String s=representativeSentence(hits.get(i).chunk().text);
   if(s==null) continue;
   String norm=s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]","");
   if(!seen.add(norm)) continue;
   out.append("\n• ").append(s).append(" [").append(i+1).append("]"); points++;
  }
  if(points==0) out.append("\n• ").append(hits.get(0).chunk().text.substring(0,Math.min(300,hits.get(0).chunk().text.length()))).append(" [1]");
  return out.toString();
 }
 /** First meaningful sentence of a chunk (skips headings/code/short lines). */
 static String representativeSentence(String text){
  for(String sentence:(text==null?"":text).replaceAll("\\s+"," ").split("(?<=[.!?])\\s+")){
   String s=sentence.trim();
   if(s.length()>=40&&s.length()<=360&&!isCodeLine(s)) return s;
  }
  return null;
 }
 /** Snippet around a section heading keyword, with citation ref, or null. */
 String sectionSnippet(List<Scored> hits,String keywordRegex){
  Pattern kw=Pattern.compile("(?i)\\b(?:"+keywordRegex+")\\b");
  for(int i=0;i<hits.size();i++){
   String text=hits.get(i).chunk().text.replaceAll("\\s+"," ").trim();
   Matcher m=kw.matcher(text);
   if(m.find()){
    int from=Math.max(0,m.start());
    int to=Math.min(text.length(),from+320);
    String snip=text.substring(from,to).trim();
    if(snip.length()>=30) return snip+(to<text.length()?"…":"")+" ["+(i+1)+"]";
   }
  }
  return null;
 }
 String buildPrompt(String q,List<Scored> hits){
  StringBuilder s=new StringBuilder("Answer only from the context. Cite sources as [1], [2]. If context is insufficient, say so. Preserve code in fenced code blocks.\n\nContext:\n");
  for(int i=0;i<hits.size();i++) s.append("[").append(i+1).append("] ").append(hits.get(i).chunk().documentName)
    .append(" p.").append(hits.get(i).chunk().pageNumber).append(": ").append(hits.get(i).chunk().text).append("\n");
  return s.append("\nQuestion: ").append(q).toString();
 }

 public String extractiveAnswer(String question,List<Scored> hits){
  if(hits.isEmpty()) return "I could not find relevant content in the indexed documents for that question. Try uploading a related PDF or asking about a specific topic, e.g. \"ownership code example\".";
  QueryAnalysis qa=analyse(question);
  double best=hits.get(0).score();
  boolean weak=best<0.45;
  StringBuilder out=new StringBuilder();
  if(qa.codeIntent()){
   List<String> blocks=new ArrayList<>(); List<Integer> refs=new ArrayList<>();
   for(int i=0;i<hits.size()&&blocks.size()<3;i++){
    for(String b:extractCodeBlocks(hits.get(i).chunk().text,2)){
     if(blocks.size()>=3)break;
     String norm=b.replaceAll("\\s+"," ").trim();
     if(blocks.stream().anyMatch(x->x.replaceAll("\\s+"," ").trim().equals(norm))) continue;
     blocks.add(b); refs.add(i+1);
    }
   }
   if(!blocks.isEmpty()){
    out.append(qa.topicText().isBlank()
      ? "You didn't name a specific topic, so here are code-heavy examples from your documents. Ask about a topic (e.g. \"threads code example\") for targeted code:\n"
      : "Here are code examples from your documents for \""+qa.topicText()+"\":\n");
    for(int i=0;i<blocks.size();i++)
     out.append("\n```\n").append(blocks.get(i)).append("\n```\nSource [").append(refs.get(i)).append("]\n");
    if(weak) out.append("\nNote: match strength is weak — ask about a specific topic for better code.");
    return out.toString().trim();
   }
   out.append("I found related text but no clear code blocks in the top matches. Ask about a specific topic, e.g. \"guessing game code\" or \"threads example\".\n\n");
  }
  // Normal question: most relevant sentences across hits, deduped, relevance order.
  Set<String> qTokens=new HashSet<>(qa.topicTokens().isEmpty()?emb.tokens(question):qa.topicTokens());
  record Cand(String sentence,int ref,double score){}
  List<Cand> cands=new ArrayList<>(); Set<String> seen=new HashSet<>();
  for(int i=0;i<hits.size();i++){
   for(String sentence:hits.get(i).chunk().text.split("(?<=[.!?])\\s+|\\R+")){
    String s=sentence.trim();
    if(s.length()<25||s.length()>420||isCodeLine(s)) continue;
    Set<String> st=new HashSet<>(emb.tokens(s));
    long overlap=qTokens.stream().filter(st::contains).count();
    if(overlap==0&&!qa.topicTokens().isEmpty()) continue;
    double score=hits.get(i).score()+0.08*overlap-Math.max(0,(s.length()-220)/2000.0);
    String norm=s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]","");
    if(!seen.add(norm)) continue;
    cands.add(new Cand(s,i+1,score));
   }
  }
  cands.sort((a,b)->Double.compare(b.score(),a.score()));
  List<String> lines=new ArrayList<>();
  for(Cand c:cands){ if(lines.size()>=5)break; lines.add("• "+c.sentence()+" ["+c.ref()+"]"); }
  if(lines.isEmpty()) lines.add("• "+hits.get(0).chunk().text.substring(0,Math.min(300,hits.get(0).chunk().text.length()))+" [1]");
  out.append(weak
    ? "Match strength is weak — this may not fully answer your question. Best sources found:\n"
    : "Based on the indexed engineering documents:\n");
  out.append(String.join("\n",lines));
  if(weak) out.append("\nTip: ask about a specific topic in the document for a stronger match.");
  return out.toString();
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
