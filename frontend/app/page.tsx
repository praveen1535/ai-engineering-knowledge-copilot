'use client';
import {useEffect,useRef,useState} from 'react';
type Doc={id:number;name:string;source:string;status:string;error?:string;pageCount:number;chunkCount:number;sizeBytes:number};
type Citation={index:number;documentName:string;pageNumber:number;chunkIndex:number;score:number;snippet:string};
type Chat={answer:string;mode:string;citations:Citation[];latencyMs:number;promptTokens:number;completionTokens:number};
type Msg={role:'user'|'assistant';text:string;chat?:Chat};
const tabs=['Copilot','Documents','Evaluation','Telemetry','Settings'] as const;
const suggestions=[
 'How does Redis cache-aside reduce API latency?',
 'Show me a WebSockets STOMP code example',
 'How does JWT authentication flow work?',
 'What is ownership in Rust? Show code',
 'How do I check if PostgreSQL uses an index scan?',
];
async function api(path:string,init?:RequestInit){const r=await fetch(path,init);const t=await r.text();let j:any;try{j=JSON.parse(t)}catch{j=null}if(!r.ok){const m=j?.error;throw new Error(typeof m==='string'&&m?m:(r.status===413?'File is too large. Maximum upload size is 25MB.':'Request failed ('+r.status+'). Please try again.'))}return j??t}
function Answer({text}:{text:string}){
 const parts=text.split(/```(?:\w+)?\n?/);
 return <div className='answer'>{parts.map((p,i)=>i%2===1
  ?<pre className='code' key={i}>{p.replace(/\n$/,'')}</pre>
  :<span key={i}>{p}</span>)}</div>;
}
const icons:Record<string,string>={Copilot:'M21 11.5a8.38 8.38 0 0 1-8.5 8.5 8.5 8.5 0 0 1-3.8-.9L3 21l1.9-5.7a8.5 8.5 0 1 1 16.1-3.8z',Documents:'M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z M14 2v6h6',Evaluation:'M9 11l3 3L22 4 M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11',Telemetry:'M3 3v18h18 M7 15l4-6 4 3 5-8',Settings:'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z M19 12a7 7 0 0 0-.1-1.2l2-1.6-2-3.4-2.4 1a7 7 0 0 0-2-1.2L14 3h-4l-.5 2.6a7 7 0 0 0-2 1.2l-2.4-1-2 3.4 2 1.6A7 7 0 0 0 5 12c0 .4 0 .8.1 1.2l-2 1.6 2 3.4 2.4-1a7 7 0 0 0 2 1.2L10 21h4l.5-2.6a7 7 0 0 0 2-1.2l2.4 1 2-3.4-2-1.6c.1-.4.1-.8.1-1.2z'};
function Icon({name}:{name:string}){return <svg viewBox='0 0 24 24' fill='none' stroke='currentColor' strokeWidth='1.8' strokeLinecap='round' strokeLinejoin='round' aria-hidden='true'><path d={icons[name]}/></svg>}
export default function Page(){
 const [tab,setTab]=useState<(typeof tabs)[number]>('Copilot');
 const [docs,setDocs]=useState<Doc[]>([]);const [q,setQ]=useState('');
 const [msgs,setMsgs]=useState<Msg[]>([]);const [busy,setBusy]=useState(false);const [err,setErr]=useState('');
 const [evals,setEvals]=useState<any[]>([]);const [tele,setTele]=useState<any>(null);const [settings,setSettings]=useState<any>(null);
 const [health,setHealth]=useState<string>('checking');
 const endRef=useRef<HTMLDivElement>(null);
 const loadDocs=()=>api('/api/documents').then(setDocs).catch(e=>setErr(String(e.message||e)));
 useEffect(()=>{loadDocs();api('/api/health').then(()=>setHealth('online')).catch(()=>setHealth('offline'))},[]);
 useEffect(()=>{endRef.current?.scrollIntoView({behavior:'smooth'})},[msgs,busy]);
 useEffect(()=>{if(tab==='Evaluation')api('/api/evaluation').then(setEvals).catch(e=>setErr(e.message));
  if(tab==='Telemetry')api('/api/telemetry').then(setTele).catch(e=>setErr(e.message));
  if(tab==='Settings')api('/api/settings').then(setSettings).catch(e=>setErr(e.message));},[tab]);
 async function ask(question?:string){
  const text=(question??q).trim(); if(!text||busy)return;
  setQ('');setErr('');setBusy(true);
  setMsgs(m=>[...m,{role:'user',text}]);
  try{const chat:Chat=await api('/api/chat',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({question:text})});
   setMsgs(m=>[...m,{role:'assistant',text:chat.answer,chat}]);}
  catch(e:any){setErr(e.message)}finally{setBusy(false)}
 }
 async function upload(e:React.ChangeEvent<HTMLInputElement>){const f=e.target.files?.[0];if(!f)return;setBusy(true);setErr('');
  const fd=new FormData();fd.append('file',f);try{await api('/api/documents',{method:'POST',body:fd});await loadDocs();}catch(x:any){setErr(x.message)}finally{setBusy(false);e.target.value=''}}
 async function runEval(){setBusy(true);try{setEvals(await api('/api/evaluation/run',{method:'POST'}))}catch(e:any){setErr(e.message)}finally{setBusy(false)}}
 const ready=docs.filter(d=>d.status==='READY').length;
 return <div className='shell'>
  <aside className='sidebar'>
   <div className='brand'><div className='logo'>AI</div><div><strong>Knowledge Copilot</strong><span>Engineering RAG</span></div></div>
   <nav>{tabs.map(t=><button key={t} className={tab===t?'active':''} onClick={()=>setTab(t)}><Icon name={t}/>{t}</button>)}</nav>
   <div className='sidefoot'>
    <div className='statusline'><span className={'dot '+health}/>{health==='online'?'Backend online':'Backend '+health}</div>
    <div className='muted small'>{ready}/{docs.length} documents ready</div>
    <div className='muted small'>Spring Boot · Next.js · PDFBox</div>
   </div>
  </aside>
  <div className='main'>
   <header className='topbar'>
    <div><h1>{tab}</h1><p>{tab==='Copilot'?'Ask questions over your engineering PDFs — grounded answers with citations.':tab==='Documents'?'Upload PDFs to extract, chunk, embed and index them.':tab==='Evaluation'?'Retrieval quality on a fixed question set.':tab==='Telemetry'?'Latency, token estimates and errors.':'Model and retrieval configuration.'}</p></div>
    <span className='pill'><span className={'dot '+health}/>{health}</span>
   </header>
   {err&&<div className='alert'>{err}</div>}

   {tab==='Copilot'&&<section className='chatwrap'>
    <div className='messages'>
     {msgs.length===0&&<div className='empty'>
       <div className='logo big'>AI</div>
       <h2>Ask your engineering documents</h2>
       <p>Upload a PDF in Documents, then ask anything. Answers come only from indexed documents, with page-level citations.</p>
       <div className='chips'>{suggestions.map(s=><button key={s} onClick={()=>ask(s)}>{s}</button>)}</div>
     </div>}
     {msgs.map((m,i)=><div key={i} className={'row '+m.role}>
       <div className='avatar'>{m.role==='user'?'You':'AI'}</div>
       <div className='bubble'>
        {m.role==='assistant'?<Answer text={m.text}/>:<div className='answer'>{m.text}</div>}
        {m.chat&&<><div className='meta'>{m.chat.mode} · {m.chat.latencyMs} ms · tokens ≈ {m.chat.promptTokens}+{m.chat.completionTokens}</div>
        {m.chat.citations.length>0&&<div className='sources'><h4>Sources</h4>
         {m.chat.citations.map(c=><div className='source' key={c.index}>
          <div className='sourcehead'><span className='srcidx'>{c.index}</span><strong>{c.documentName}</strong><span className='muted'>p.{c.pageNumber} · chunk {c.chunkIndex}</span><span className='score'>{c.score.toFixed(3)}</span></div>
          <p>{c.snippet}</p></div>)}
        </div>}</>}
       </div></div>)}
     {busy&&<div className='row assistant'><div className='avatar'>AI</div><div className='bubble typing'><span/><span/><span/></div></div>}
     <div ref={endRef}/>
    </div>
    {msgs.length>0&&<div className='chips inline'>{suggestions.slice(0,3).map(s=><button key={s} onClick={()=>ask(s)}>{s}</button>)}</div>}
    <form className='composer' onSubmit={e=>{e.preventDefault();ask()}}>
     <textarea rows={2} value={q} onChange={e=>setQ(e.target.value)}
       onKeyDown={e=>{if(e.key==='Enter'&&!e.shiftKey){e.preventDefault();ask()}}}
       placeholder='Ask about your documents…  (Enter to send, Shift+Enter for new line)'/>
     <button className='send' disabled={busy||!q.trim()} aria-label='Send'>
      <svg viewBox='0 0 24 24' fill='none' stroke='currentColor' strokeWidth='2' strokeLinecap='round' strokeLinejoin='round'><path d='M22 2 11 13 M22 2l-7 20-4-9-9-4z'/></svg>
     </button>
    </form>
    <p className='disclaimer'>Local grounded mode answers only from indexed PDFs. Verify citations before relying on an answer.</p>
   </section>}

   {tab==='Documents'&&<section className='panel'>
    <div className='panelhead'><div><h2>Document library</h2><p className='muted'>PDF upload → PDFBox extraction → chunking → local embeddings → vector search.</p></div>
     <label className='btn uploadbtn'>{busy?'Uploading…':'Upload PDF'}<input type='file' accept='application/pdf' onChange={upload} disabled={busy} hidden/></label></div>
    <div className='docgrid'>{docs.map(d=><article className='doccard' key={d.id}>
      <div className='docicon'><Icon name='Documents'/></div>
      <h3 title={d.name}>{d.name}</h3>
      {d.error&&<p className='err'>{d.error}</p>}
      <div className='docmeta'><span className={'badge '+(d.status==='READY'?'ok':'warn')}>{d.status}</span><span className='badge ghost'>{d.source}</span></div>
      <dl><div><dt>Pages</dt><dd>{d.pageCount}</dd></div><div><dt>Chunks</dt><dd>{d.chunkCount}</dd></div><div><dt>Size</dt><dd>{d.sizeBytes>1048576?(d.sizeBytes/1048576).toFixed(1)+' MB':Math.max(1,Math.round(d.sizeBytes/1024))+' KB'}</dd></div></dl>
      {d.source==='UPLOAD'&&<button className='danger' onClick={async()=>{await api('/api/documents/'+d.id,{method:'DELETE'});loadDocs()}}>Delete</button>}
     </article>)}
     {docs.length===0&&<p className='muted'>No documents yet. Upload a PDF to get started.</p>}
    </div></section>}

   {tab==='Evaluation'&&<section className='panel'>
    <div className='panelhead'><div><h2>Evaluation</h2><p className='muted'>Fixed questions over seeded docs: retrieval hit, precision proxy, citation coverage, latency, failure cases.</p></div>
     <button className='btn' disabled={busy} onClick={runEval}>{busy?'Running…':'Run evaluation'}</button></div>
    {evals.length>0&&<div className='stats'>
     <div className='statcard'><span>{evals.filter((e:any)=>e.retrievalHit).length}/{evals.length}</span><label>Retrieval hits</label></div>
     <div className='statcard'><span>{(evals.reduce((a:any,e:any)=>a+e.precisionProxy,0)/evals.length).toFixed(2)}</span><label>Avg precision proxy</label></div>
     <div className='statcard'><span>{Math.round(evals.reduce((a:any,e:any)=>a+e.latencyMs,0)/evals.length)} ms</span><label>Avg latency</label></div>
    </div>}
    <div className='tablewrap'><table><thead><tr><th>Question</th><th>Expected doc</th><th>Hit</th><th>Precision</th><th>Citations</th><th>Latency</th><th>Failure case</th></tr></thead><tbody>
    {evals.map((e:any)=><tr key={e.id}><td>{e.question}</td><td>{e.expectedDocument||'—'}</td><td><span className={'badge '+(e.retrievalHit?'ok':'bad')}>{e.retrievalHit?'Hit':'Miss'}</span></td><td>{e.precisionProxy}</td><td>{e.citationCoverage}</td><td>{e.latencyMs} ms</td><td className='muted'>{e.failureCase||'—'}</td></tr>)}
    </tbody></table></div></section>}

   {tab==='Telemetry'&&<section className='panel'>
    <div className='panelhead'><div><h2>Telemetry</h2><p className='muted'>Every chat and evaluation run, with latency and estimated tokens.</p></div></div>
    {tele&&<><div className='stats'>
     <div className='statcard'><span>{tele.summary.events}</span><label>Events</label></div>
     <div className='statcard'><span>{tele.summary.avgLatencyMs} ms</span><label>Avg latency</label></div>
     <div className='statcard'><span>{tele.summary.totalTokensEstimated}</span><label>Tokens (est.)</label></div>
     <div className='statcard'><span>{tele.summary.errors}</span><label>Errors</label></div></div>
    <div className='tablewrap'><table><thead><tr><th>Operation</th><th>Latency</th><th>Tokens</th><th>Retrieved</th><th>Status</th><th>Detail</th></tr></thead><tbody>
    {tele.recent.map((r:any)=><tr key={r.id}><td>{r.operation}</td><td>{r.latencyMs} ms</td><td>{r.promptTokens}+{r.completionTokens}</td><td>{r.retrievedChunks}</td><td><span className={'badge '+(r.success?'ok':'bad')}>{r.success?'OK':'Error'}</span></td><td className='muted'>{r.detail}</td></tr>)}
    </tbody></table></div></>}</section>}

   {tab==='Settings'&&<section className='panel narrow'>
    <div className='panelhead'><div><h2>Settings</h2><p className='muted'>Runtime configuration. Secrets are never shown.</p></div></div>
    {settings&&<div className='settings'>{Object.entries(settings).map(([k,v])=>
      <div className='settingrow' key={k}><label>{k}</label><span>{String(v)}</span></div>)}</div>}
    <div className='note'>Set <code>LLM_BASE_URL</code>, <code>LLM_API_KEY</code> and <code>LLM_MODEL</code> (OpenAI-compatible) in the deployment environment to enable a hosted LLM. Without them, grounded extractive answers keep the demo free.</div>
   </section>}
  </div>
 </div>;
}
