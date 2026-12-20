package com.praveen.copilot.service;
import org.springframework.stereotype.Service;
import java.util.*;
/** Local deterministic embedding: hashed unigrams+bigrams, TF-weighted, L2-normalized (256 dims).
    No API key/cost; swap with an external embedding provider behind this class if needed. */
@Service
public class EmbeddingService{
 public static final int DIM=256;
 static final Set<String> STOP=Set.of("the","a","an","and","or","of","to","in","is","are","what","how","why","when","for","with","on","by","from","that","this","it","as","be","can","do","does");
 public List<String> tokens(String text){
  List<String> out=new ArrayList<>();
  for(String t:text.toLowerCase(Locale.ROOT).split("[^a-z0-9+#.]+")) if(t.length()>1&&!STOP.contains(t)) out.add(t);
  return out;
 }
 public double[] embed(String text){
  double[] v=new double[DIM]; List<String> ts=tokens(text);
  for(int i=0;i<ts.size();i++){ add(v,ts.get(i),1.0); if(i+1<ts.size()) add(v,ts.get(i)+"_"+ts.get(i+1),0.6); }
  double n=0; for(double x:v)n+=x*x; n=Math.sqrt(n);
  if(n>0) for(int i=0;i<DIM;i++)v[i]/=n;
  return v;
 }
 private void add(double[] v,String t,double w){ int h=Math.floorMod(t.hashCode(),DIM); v[h]+=w; }
 public String encode(double[] v){ StringBuilder s=new StringBuilder(); for(int i=0;i<v.length;i++){ if(i>0)s.append(','); s.append(String.format(Locale.ROOT,"%.5f",v[i])); } return s.toString(); }
 public double[] decode(String s){ if(s==null||s.isBlank())return new double[DIM]; String[] p=s.split(","); double[] v=new double[p.length]; for(int i=0;i<p.length;i++)v[i]=Double.parseDouble(p[i]); return v; }
 public double cosine(double[] a,double[] b){ double d=0; int n=Math.min(a.length,b.length); for(int i=0;i<n;i++)d+=a[i]*b[i]; return d; } // vectors are normalized
}
