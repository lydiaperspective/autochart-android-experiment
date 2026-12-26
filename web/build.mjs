import {build} from 'esbuild'
import fs from 'node:fs'
import path from 'node:path'
import {fileURLToPath} from 'node:url'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const outdir='../app/src/main/assets/engine'
fs.mkdirSync(outdir,{recursive:true})
// Android owns the verified disk store. Avoid a second, quota-limited
// copy of every ONNX graph inside the WebView Cache API.
const diskStore={name:'android-models',setup(build){
  build.onLoad({filter:/engine\/web\/modelStore\.mjs$/},({path})=>{
    const original=fs.readFileSync(path,'utf8')
    const contents=original.replace('if (!globalThis.caches)', 'if (true)')
      .replace(/export async function missingModelFiles\([^\n]+\n[\s\S]*?\n}/,
        'export async function missingModelFiles(){return {urls:[],sizes:[],total:0}}')
      .replace(/export async function fetchModelFile\([^\n]+\n[\s\S]*?\n}/,
        `export async function fetchModelFile(url){
           const response=await fetch(url)
           if(!response.ok) throw Error('Missing local model '+url)
           return new Uint8Array(await response.arrayBuffer())
         }`)
    if(!contents.includes('Missing local model')||!contents.includes('missingModelFiles()')) throw Error('Check upstream model storage API')
    return {contents,loader:'js'}
  })
}}
const options={plugins:[diskStore],absWorkingDir:process.cwd(),bundle:true,format:'esm',target:'chrome115',minify:true,nodePaths:[path.resolve('node_modules')],define:{'import.meta.env.DEV':'false'}}
for(const [name,entry] of Object.entries({main:'main.js',worker:'../upstream/engine/web/engine.worker.mjs',stftWorker:'../upstream/engine/web/stftWorker.mjs'})){
  await build({...options,entryPoints:[entry],outfile:outdir+'/'+name+'.mjs'})
}
for(const ext of ['mjs','wasm']){
  const name='ort-wasm-simd-threaded.asyncify.'+ext
  fs.copyFileSync('node_modules/onnxruntime-web/dist/'+name,outdir+'/'+name)
}
fs.writeFileSync(outdir+'/index.html','<!doctype html><meta charset="utf-8"><script type="module" src="./main.mjs"></script>')
for (const file of ['LICENSE','NOTICE','LICENSE-MODELS.md']) fs.copyFileSync('../upstream/'+file,outdir+'/'+file)
const catalog=JSON.parse(fs.readFileSync('../upstream/engine/catalog.json'))
const files={}
for(const c of catalog.components){
  const repo=catalog.repos[c.repo||'legacy']
  for(const f of c.files) if(f.source==='remote') files[f.path]={
    url:'https://huggingface.co/'+repo.hub+'/resolve/'+repo.revision+'/'+f.path,
    sha:f.sha256,size:f.size,id:c.id,gpuOnly:f.devices?.length===1&&f.devices[0]==='webgpu'
  }
}
fs.writeFileSync(outdir+'/files.json',JSON.stringify(files))
fs.cpSync('../upstream/engine/licenses',outdir+'/licenses',{recursive:true})
// Include upstream and runtime acknowledgments with the distributable.
const licenses=[]
for(const name of fs.readdirSync('node_modules')){
  const dir='node_modules/'+name
  if(name.startsWith('.')||name.startsWith('@')||name==='esbuild') continue
  for(const file of fs.readdirSync(dir).filter(f=>/^licen[sc]e(\.txt|\.md)?$/i.test(f))){
    licenses.push(name+'\n'+fs.readFileSync(dir+'/'+file,'utf8'))
  }
}
fs.writeFileSync(outdir+'/dependencies.txt',licenses.join('\n\n')+'\n'+fs.readFileSync('ORT-LICENSE','utf8'))
