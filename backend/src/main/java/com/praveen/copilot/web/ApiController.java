package com.praveen.copilot.web;
import com.praveen.copilot.model.*;
import com.praveen.copilot.repo.Telemetry;
import com.praveen.copilot.service.*;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
@RestController @RequestMapping("/api") @CrossOrigin(origins="*")
public class ApiController{
 private final DocumentService docs; private final ChatService chat; private final EvalService eval; private final Telemetry telemetry;
 public ApiController(DocumentService d,ChatService c,EvalService e,Telemetry t){docs=d;chat=c;eval=e;telemetry=t;}
 public record ChatRequest(@NotBlank @Size(max=2000) String question){}
 @GetMapping("/health") public Map<String,Object> health(){ return Map.of("status","UP","service","ai-engineering-knowledge-copilot"); }
 @GetMapping("/documents") public List<DocumentEntity> documents(){ return docs.list(); }
 @PostMapping(value="/documents",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file){
  try{ return ResponseEntity.status(HttpStatus.CREATED).body(docs.upload(file)); }
  catch(IllegalArgumentException ex){ return ResponseEntity.badRequest().body(Map.of("error",ex.getMessage())); }
  catch(Exception ex){ return ResponseEntity.status(422).body(Map.of("error","Upload failed: "+String.valueOf(ex.getMessage()))); }
 }
 @DeleteMapping("/documents/{id}") public ResponseEntity<Void> delete(@PathVariable Long id){ docs.delete(id); return ResponseEntity.noContent().build(); }
 @PostMapping("/chat") public ChatService.Result chat(@RequestBody @jakarta.validation.Valid ChatRequest req){ return chat.ask(req.question()); }
 @GetMapping("/evaluation") public List<EvalEntity> evaluation(){ var l=eval.latest(); return l.isEmpty()?eval.run():l; }
 @PostMapping("/evaluation/run") public List<EvalEntity> runEval(){ return eval.run(); }
 @GetMapping("/telemetry") public Map<String,Object> telemetry(){
  var rows=telemetry.findTop50ByOrderByIdDesc();
  double avg=rows.stream().mapToLong(r->r.latencyMs).average().orElse(0);
  long tokens=rows.stream().mapToLong(r->(long)r.promptTokens+r.completionTokens).sum();
  long errors=rows.stream().filter(r->!r.success).count();
  return Map.of("summary",Map.of("events",rows.size(),"avgLatencyMs",Math.round(avg),"totalTokensEstimated",tokens,"errors",errors),"recent",rows);
 }
 @GetMapping("/settings") public Map<String,Object> settings(){
  return Map.of("llmConfigured",chat.llmConfigured(),"llmModel",chat.llmModel(),"mode",chat.llmConfigured()?"LLM with local fallback":"LOCAL_GROUNDED (free demo, no API key)",
   "embeddingModel","local-hashed-tfidf-256","vectorStore","database vectors + Java cosine search","retrievalTopK",chat.topK(),
   "chunkSizeChars",900,"chunkOverlapChars",150,"database","PostgreSQL via SPRING_DATASOURCE_URL, H2 file fallback");
 }
 @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
 public ResponseEntity<?> invalid(Exception ex){ return ResponseEntity.badRequest().body(Map.of("error","Question must not be blank")); }
 @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
 public ResponseEntity<?> tooLarge(Exception ex){ return ResponseEntity.status(413).body(Map.of("error","File is too large. Maximum upload size is 25MB.")); }
 @ExceptionHandler({org.springframework.web.multipart.MultipartException.class,
   org.springframework.web.multipart.support.MissingServletRequestPartException.class})
 public ResponseEntity<?> badUpload(Exception ex){ return ResponseEntity.badRequest().body(Map.of("error","Upload could not be read. Choose a PDF file (max 25MB) and try again.")); }
 @ExceptionHandler(IllegalArgumentException.class)
 public ResponseEntity<?> badArg(IllegalArgumentException ex){ return ResponseEntity.badRequest().body(Map.of("error",String.valueOf(ex.getMessage()))); }
 @ExceptionHandler(Exception.class)
 public ResponseEntity<?> unexpected(Exception ex){ return ResponseEntity.status(500).body(Map.of("error","Something went wrong on the server. Please try again.")); }
}
