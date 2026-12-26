import manifest from '../upstream/engine/manifest.json'
import {decodeAudioFile} from '../upstream/engine/web/audio.mjs'
import {removeStemsExcept} from '../upstream/engine/web/stemStore.mjs'
import {buildGenerationSettings,DEFAULT_GENERATION_CONTROLS,SOURCE_CHART_TIMING_DETECTOR_ID} from '../upstream/src/data/generationSettings.js'
import {createFinalChartVersion} from '../upstream/src/services/chartVersions.js'
import {buildGeneratedVersion} from '../upstream/shared/generatedVersion.js'
import {partTakeUpdate} from '../upstream/shared/partTake.js'
import {withPartTracks,chartTiming,tickToMs} from '../upstream/shared/partTracks.js'
import {exportChartMetadata} from '../upstream/shared/chartProvenance.js'
import {exportNotesFile} from '../upstream/shared/vocalsExport.js'
import {buildSongIni} from '../upstream/shared/songIni.js'

const send = data => Tablet.post(JSON.stringify(data))
let worker
function generate(job,progress){
  return new Promise((resolve,reject)=>{
    worker=new Worker('./worker.mjs',{type:'module'})
    worker.onerror=e=>reject(Error(e.message||'Engine worker stopped'))
    worker.onmessage=({data})=>{
      if(data.type==='error') reject(Error(data.message))
      if(data.type==='result') resolve(data.result)
      if(data.type==='event') {
        const e=data.event
        if(e.type==='stage') progress(e.downloading?'Downloading models':e.stage, e.progress,e.device)
        if(e.type==='runtime_fallback') progress('Switching to CPU',0,'cpu')
      }
    }
    worker.postMessage({id:crypto.randomUUID(),kind:'generate',type:'job',job,
      modelSource:new URL('./models',location.href).href,wasmPaths:new URL('./',location.href).href})
  }).finally(()=>worker?.terminate())
}
function preview(text,level){
  const timing=chartTiming(text),rows=[]
  let active=false
  for(const line of text.split('\n')){
    if(line.trim().startsWith('[')) active=line.trim().toLowerCase()==='['+level+'single]'
    const note=active&&line.match(/^\s*(\d+)\s*=\s*N\s+([0-47])\s+(\d+)/)
    if(note) rows.push([Math.round(tickToMs(timing,+note[1])+timing.offsetMs),+note[2]])
  }
  return rows
}
async function run({title,artist,level,band,vocals,device}){
  const bytes=await (await fetch('./song',{cache:'no-store'})).arrayBuffer()
  const audioSha256=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',bytes)),b=>b.toString(16).padStart(2,'0')).join('')
  await removeStemsExcept(new Set([audioSha256]))
  const audio=await decodeAudioFile(bytes)
  const meta={title,artist,durationSec:audio.left.length/audio.sampleRate}
  const song={meta,versions:[],parts:{}}, slotVersions={}
  const levels=level==='all'?['hard','expert','medium','easy']:[level]
  const jobs=levels.flatMap(d=>(band?['guitar','bass','drums']:['guitar']).map(p=>[p,d]))
  if(vocals) jobs.push(['vocals','expert'])
  // Keep the last unfinished song only. Cache exhaustion must never
  // prevent a completed result from reaching the Android export picker.
  const key=JSON.stringify(['ced7d2a',audioSha256,jobs])
  let saved=[]
  try {
    const last=JSON.parse(localStorage.getItem('pending'))
    if(last?.key===key) saved=last.results
    else localStorage.removeItem('pending')
  } catch {}
  for(const [i,[part,difficulty]] of jobs.entries()){
    const name=part==='vocals'?'vocals-small':part
    const generatorId='autochart.fretformer.v3-'+name+'-onnx'
    const generator=manifest.generators.find(g=>g.id===generatorId)
    const modelUrl=new URL('./models/'+generator.models.onnxFolder+'/',location.href).href
    const sourceChartText=slotVersions[levels[0]]?.chart.text
    const controls={...DEFAULT_GENERATION_CONTROLS,difficulty,seedMode:'fixed',seed:'1060'}
    if(sourceChartText) controls.timingDetector=SOURCE_CHART_TIMING_DETECTOR_ID
    const {generation}=buildGenerationSettings({generatorId,generator,part,controls})
    const job={generatorId,generator,modelUrl,sourceChartText,generation,difficulty,device,
      part,metadata:meta,title,audio,audioSha256,engineVersion:manifest.engineVersion,
      separationId:'demucs_default',sourceTransform:{leadInSilenceMs:0,key:'lead-in:0'}}
    const progress=(stage,fraction,backend)=>send({step:i+1,total:jobs.length,stage,fraction,backend,
      label:part==='vocals'?'Vocals · Small':part+' · '+difficulty})
    progress('Preparing',0)
    const result=saved[i]??await generate(job,progress)
    if(!result.chartText) throw Error('Empty chart for '+part)
    saved[i]=result
    try { localStorage.setItem('pending',JSON.stringify({key,results:saved})) } catch {}
    if(part==='guitar'){
      const version=buildGeneratedVersion(result,null,job,i+1,{id:result.jobId})
      slotVersions[difficulty]=version
      song.versions.push(version)
    } else Object.assign(song,partTakeUpdate(song,result,job).patch)
  }
  const final=createFinalChartVersion({song,slotVersions,versions:song.versions,baseVersion:song.versions[0]})
  const merged=withPartTracks(final.chart.text,song,0)
  const exp=exportChartMetadata({...final,chart:{text:merged.chartText}},meta,song.versions,merged.parts)
  const file=exportNotesFile(exp.chartText,song,0)
  const ini=buildSongIni(exp.meta,{proDrums:band,...file.ini})
  const data=typeof file.data==='string'?new TextEncoder().encode(file.data):file.data
  let raw=''
  for(let i=0;i<data.length;i+=8192) raw+=String.fromCharCode(...data.subarray(i,i+8192))
  send({name:file.name,data:btoa(raw),ini,notes:preview(exp.chartText,levels[0]),sung:file.sungVocals})
  try { localStorage.removeItem('pending') } catch {}
}
window.chart=options=>run(options).catch(e=>send({error:String(e.message||e)}))
send({ready:true})
