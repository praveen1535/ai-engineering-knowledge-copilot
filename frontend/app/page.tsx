'use client';
import {useEffect,useState} from 'react';
type Doc={id:number;name:string;source:string;status:string;error?:string;pageCount:number;chunkCount:number;sizeBytes:number};
type Citation={index:number;documentName:string;pageNumber:number;chunkIndex:number;score:number;snippet:string};
type Chat={answer:string;mode:string;citations:Citation[];latencyMs:number;promptTokens:number;completionTokens:number};
const tabs=['Copilot','Documents','Evaluation','Telemetry','Settings'] as const;
async function api(path:string,init?:RequestInit){const r=await fetch(path,init);const t=await r.text();let j:any;try{j=JSON.parse(t)}catch{j=t}if(!r.ok)throw new Error(j?.error||t||r.statusText);return j}
export default function Page(){
 const [tab,setTab]=useState<(typeof tabs)[number]>('Copilot');
 const [docs,setDocs]=useState<Doc[]>([]);const [q,setQ]=useState('How does Redis cache-aside reduce API latency?');
 const [chat,setChat]=useState<Chat|null>(null);const [busy,setBusy]=useState(false);const [err,setErr]=useState('');
 const [evals,setEvals]=useState<any[]>([]);const [tele,setTele]=useState<any>(null);const [settings,setSettings]=useState<any>(null);
 const loadDocs=()=>api('/api/documents').then(setDocs).catch(e=>setErr(String(e.message||e)));
 useEffect(()=>{loadDocs()},[]);
 useEffect(()=>{if(tab==='Evaluation')api('/api/evaluation').then(setEvals).catch(e=>setErr(e.message));
  if(tab==='Telemetry')api('/api/telemetry').then(setTele).catch(e=>setErr(e.message));
  if(tab==='Settings')api('/api/settings').then(setSettings).catch(e=>setErr(e.message));},[tab]);
 async function ask(){setBusy(true);setErr('');try{setChat(await api('/api/chat',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({question:q})}));}catch(e:any){setErr(e.message)}finally{setBusy(false)}}
 async function upload(e:React.ChangeEvent<HTMLInputElement>){const f=e.target.files?.[0];if(!f)return;setBusy(true);setErr('');
  const fd=new FormData();fd.append('file',f);try{await api('/api/documents',{method:'POST',body:fd});await loadDocs();}catch(x:any){setErr(x.message)}finally{setBusy(false)}}
 async function runEval(){setBusy(true);try{setEvals(await api('/api/evaluation/run',{method:'POST'}))}catch(e:any){setErr(e.message)}finally{setBusy(false)}}
 return <main className='wrap'>
  <header><span className='badge'>Spring Boot RAG • Next.js TypeScript</span><h1>AI Engineering Knowledge Copilot</h1>
  <p>Upload engineering PDFs → ask questions → get grounded answers with citations. Free demo runs in local grounded mode when no LLM key is configured.</p></header>
  <nav className='tabs'>{tabs.map(t=><button key={t} className={tab===t?'active':''} onClick={()=>setTab(t)}>{t}</button>)}</nav>
  {err&&<div className='card err'>{err}</div>}
  {tab==='Copilot'&&<section className='card'><h2>Ask your engineering docs</h2>
   <textarea rows={3} value={q} onChange={e=>setQ(e.target.value)} placeholder='Ask about Spring Boot, PostgreSQL, Redis, JWT, Docker, WebSockets…'/>
   <button className='btn' disabled={busy||!q.trim()} onClick={ask}>{busy?'Thinking…':'Ask Copilot'}</button>
   {chat&&<div><p className='muted'>Mode: {chat.mode} • {chat.latencyMs} ms • tokens ≈ {chat.promptTokens}+{chat.completionTokens}</p>
    <div className='answer'>{chat.answer}</div><h3>Sources</h3>
    {chat.citations.map(c=><div className='cite' key={c.index}><b>[{c.index}] {c.documentName}</b> — page {c.pageNumber}, chunk {c.chunkIndex}, score {c.score}<div className='muted'>{c.snippet}</div></div>)}
   </div>}</section>}
  {tab==='Documents'&&<section className='card'><h2>Documents</h2><p className='muted'>PDF upload → PDFBox extraction → chunking → local embeddings → vector search index.</p>
   <input type='file' accept='application/pdf' onChange={upload} disabled={busy}/>
   <table><thead><tr><th>Name</th><th>Source</th><th>Status</th><th>Pages</th><th>Chunks</th><th></th></tr></thead><tbody>
   {docs.map(d=><tr key={d.id}><td>{d.name}{d.error&&<div className='err'>{d.error}</div>}</td><td>{d.source}</td><td><span className='badge'>{d.status}</span></td><td>{d.pageCount}</td><td>{d.chunkCount}</td>
   <td>{d.source==='UPLOAD'&&<button onClick={async()=>{await api('/api/documents/'+d.id,{method:'DELETE'});loadDocs()}}>Delete</button>}</td></tr>)}
   </tbody></table></section>}
  {tab==='Evaluation'&&<section className='card'><h2>Evaluation</h2><p className='muted'>Fixed question set over seeded docs: retrieval hit, precision proxy, citation coverage, latency, failure cases.</p>
   <button className='btn' disabled={busy} onClick={runEval}>Run evaluation</button>
   <table><thead><tr><th>Question</th><th>Expected doc</th><th>Hit</th><th>Precision</th><th>Citations</th><th>Latency</th><th>Failure case</th></tr></thead><tbody>
   {evals.map((e:any)=><tr key={e.id}><td>{e.question}</td><td>{e.expectedDocument||'—'}</td><td>{e.retrievalHit?'✅':'❌'}</td><td>{e.precisionProxy}</td><td>{e.citationCoverage}</td><td>{e.latencyMs} ms</td><td>{e.failureCase}</td></tr>)}
   </tbody></table></section>}
  {tab==='Telemetry'&&<section className='card'><h2>Telemetry</h2>{tele&&<>
   <div className='grid'><div className='card'><div className='stat'>{tele.summary.events}</div>events</div>
   <div className='card'><div className='stat'>{tele.summary.avgLatencyMs} ms</div>avg latency</div>
   <div className='card'><div className='stat'>{tele.summary.totalTokensEstimated}</div>tokens (est.)</div>
   <div className='card'><div className='stat'>{tele.summary.errors}</div>errors</div></div>
   <table><thead><tr><th>Operation</th><th>Latency</th><th>Tokens</th><th>Retrieved</th><th>OK</th><th>Detail</th></tr></thead><tbody>
   {tele.recent.map((r:any)=><tr key={r.id}><td>{r.operation}</td><td>{r.latencyMs} ms</td><td>{r.promptTokens}+{r.completionTokens}</td><td>{r.retrievedChunks}</td><td>{r.success?'✅':'❌'}</td><td>{r.detail}</td></tr>)}
   </tbody></table></>}</section>}
  {tab==='Settings'&&<section className='card'><h2>Settings</h2>{settings&&<table><tbody>
   {Object.entries(settings).map(([k,v])=><tr key={k}><th>{k}</th><td>{String(v)}</td></tr>)}
   </tbody></table>}<p className='muted'>Set LLM_BASE_URL, LLM_API_KEY and LLM_MODEL (OpenAI-compatible) in the deployment environment to enable a hosted LLM. Secrets are never shown here. Without them, grounded extractive answers keep the demo free.</p></section>}
 </main>;
}
