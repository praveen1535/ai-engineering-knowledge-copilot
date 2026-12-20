package com.praveen.copilot.model;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="documents")
public class DocumentEntity{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 public String name; public String source; public String status; public String error;
 public int pageCount; public int chunkCount; public long sizeBytes;
 public Instant createdAt=Instant.now();
 public DocumentEntity(){} public DocumentEntity(String n,String s){name=n;source=s;status="PROCESSING";}
}
