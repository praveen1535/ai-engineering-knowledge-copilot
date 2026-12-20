package com.praveen.copilot.model;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="eval_results")
public class EvalEntity{
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(length=1000) public String question; public String expectedDocument;
 public boolean retrievalHit; public double precisionProxy; public double citationCoverage;
 public long latencyMs; @Column(length=2000) public String failureCase; public Instant createdAt=Instant.now();
 public EvalEntity(){}
}
