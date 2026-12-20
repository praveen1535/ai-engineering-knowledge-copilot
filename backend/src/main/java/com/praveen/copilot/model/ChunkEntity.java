package com.praveen.copilot.model;
import jakarta.persistence.*;
@Entity @Table(name="chunks")
public class ChunkEntity{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 public Long documentId; public String documentName; public int pageNumber; public int chunkIndex;
 @Column(length=8000) public String text;
 @Column(length=12000) public String embedding; // comma-separated normalized vector; cosine in Java (pgvector-compatible design, no extension needed)
 public ChunkEntity(){} public ChunkEntity(Long d,String n,int p,int i,String t,String e){documentId=d;documentName=n;pageNumber=p;chunkIndex=i;text=t;embedding=e;}
}
