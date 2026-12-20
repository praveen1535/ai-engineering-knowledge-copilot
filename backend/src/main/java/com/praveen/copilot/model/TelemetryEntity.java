package com.praveen.copilot.model;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="telemetry")
public class TelemetryEntity{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 public String operation; public long latencyMs; public int promptTokens; public int completionTokens;
 public int retrievedChunks; public boolean success; @Column(length=1000) public String detail;
 public Instant createdAt=Instant.now();
 public TelemetryEntity(){} public TelemetryEntity(String o,long l,int p,int c,int r,boolean s,String d){operation=o;latencyMs=l;promptTokens=p;completionTokens=c;retrievedChunks=r;success=s;detail=d;}
}
