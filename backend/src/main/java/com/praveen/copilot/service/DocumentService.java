package com.praveen.copilot.service;
import com.praveen.copilot.model.*;
import com.praveen.copilot.repo.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.*;
@Service
public class DocumentService{
 private final Documents docs; private final Chunks chunks; private final EmbeddingService emb; private final Telemetry telemetry;
 public DocumentService(Documents d,Chunks c,EmbeddingService e,Telemetry t){docs=d;chunks=c;emb=e;telemetry=t;}
 public List<DocumentEntity> list(){ return docs.findAllByOrderByIdDesc(); }

 @Transactional
 public DocumentEntity upload(MultipartFile file) throws IOException{
  long start=System.currentTimeMillis();
  String name=file.getOriginalFilename()==null?"upload.pdf":file.getOriginalFilename();
  if(file.isEmpty()) throw new IllegalArgumentException("Uploaded file is empty");
  if(!name.toLowerCase(Locale.ROOT).endsWith(".pdf")) throw new IllegalArgumentException("Only PDF files are supported");
  DocumentEntity doc=new DocumentEntity(name,"UPLOAD"); doc.sizeBytes=file.getSize(); doc=docs.save(doc);
  try{
   List<String> pages=extractPages(file.getBytes());
   index(doc,pages);
   telemetry.save(new TelemetryEntity("UPLOAD",System.currentTimeMillis()-start,0,0,doc.chunkCount,true,name));
  }catch(Exception ex){
   doc.status="FAILED"; doc.error=ex.getMessage(); docs.save(doc);
   telemetry.save(new TelemetryEntity("UPLOAD",System.currentTimeMillis()-start,0,0,0,false,ex.getMessage()));
   if(ex instanceof IOException io) throw io; throw new IOException(ex.getMessage(),ex);
  }
  return doc;
 }
 public List<String> extractPages(byte[] bytes) throws IOException{
  try(PDDocument pdf=Loader.loadPDF(bytes)){
   if(pdf.getNumberOfPages()==0) throw new IOException("PDF has no pages");
   List<String> pages=new ArrayList<>(); PDFTextStripper stripper=new PDFTextStripper();
   for(int p=1;p<=pdf.getNumberOfPages();p++){ stripper.setStartPage(p); stripper.setEndPage(p); pages.add(stripper.getText(pdf).trim()); }
   if(pages.stream().allMatch(String::isBlank)) throw new IOException("No extractable text found (scanned/empty PDF). OCR is not enabled.");
   return pages;
  }
 }
 /** Chunk each page (~900 chars, 150 overlap), embed, persist. */
 @Transactional
 public void index(DocumentEntity doc,List<String> pages){
  chunks.deleteByDocumentId(doc.id);
  int idx=0;
  for(int p=0;p<pages.size();p++){
   String text=pages.get(p).replaceAll("\\s+"," ").trim(); if(text.isBlank()) continue;
   for(int s=0;s<text.length();s+=750){
    String chunk=text.substring(s,Math.min(text.length(),s+900)).trim();
    if(chunk.length()<40) continue;
    chunks.save(new ChunkEntity(doc.id,doc.name,p+1,idx++,chunk,emb.encode(emb.embed(chunk))));
    if(s+900>=text.length()) break;
   }
  }
  if(idx==0) throw new IllegalStateException("Chunking produced no chunks — document text too short/empty");
  doc.pageCount=pages.size(); doc.chunkCount=idx; doc.status="READY"; doc.error=null; docs.save(doc);
 }
 @Transactional public void delete(Long id){ chunks.deleteByDocumentId(id); docs.deleteById(id); }
}
