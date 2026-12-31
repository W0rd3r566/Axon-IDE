const fs = require("node:fs"), esbuild = require("esbuild")
const dir = "../app/src/main/assets/generated/"
fs.mkdirSync(dir,{recursive:true})
for (let name of ["editor","lua"]) esbuild.buildSync({
  entryPoints:[name+".js"],bundle:true,minify:true,platform:"browser",target:"chrome100",
  outfile:dir+name+".js",define:{"process.env.FENGARICONF":"undefined","process":"undefined"}
})
for(let file of ["skulpt.min.js","skulpt-stdlib.js"]) fs.copyFileSync("node_modules/skulpt/dist/"+file,dir+file)
for(let set of ["latin","cyrillic"]) fs.copyFileSync("node_modules/@fontsource/jetbrains-mono/files/jetbrains-mono-"+set+"-400-normal.woff2",dir+set+".woff2")
let credits=[]
for (let dep of Object.keys(require("./package-lock.json").packages)) {
  if(!dep || dep.includes("esbuild")) continue
  if(!fs.existsSync(dep)) continue
  const meta = require("./"+dep+"/package.json")
  const file=fs.readdirSync(dep).find(n=>/^licen[cs]e(\.\w+)?$/i.test(n))
  credits.push(meta.name+" "+meta.version+" "+meta.license+"\n"+(file?fs.readFileSync(dep+"/"+file,"utf8"):""))
}
fs.writeFileSync(dir+"licenses.txt",credits.join("\n\n"))

// Devicon v2.17.0, pinned SVGs from devicons/devicon@54cfe13ac10eaa1ef817a343ab0a9437eb3c2e08
const {Resvg}=require('@resvg/resvg-js')
fs.mkdirSync(dir+'icons',{recursive:true})
for(const svg of fs.readdirSync('devicon').filter(f=>f.endsWith('.svg'))){
  const renderer=new Resvg(fs.readFileSync('devicon/'+svg),{fitTo:{mode:'width',value:144}})
  fs.writeFileSync(dir+'icons/'+svg.replace('.svg','.png'), renderer.render().asPng())
}
fs.appendFileSync(dir+'licenses.txt',"\n\nDevicon 2.17.0 • https://github.com/devicons/devicon\n"+fs.readFileSync('devicon/LICENSE','utf8'))
fs.appendFileSync(dir+'licenses.txt',"\n\n"+fs.readFileSync('../app/src/main/assets/google-sans-ofl.txt','utf8'))
fs.mkdirSync(dir+'providers',{recursive:true})
for(const id of 'openai claude gemini deepseek qwen grok meta mistral cohere kimi ollama perplexity microsoft minimax nvidia zai'.split(' ')){
  const file='node_modules/@lobehub/icons-static-svg/icons/'+id
  const svg=fs.readFileSync(fs.existsSync(file+'-color.svg')?file+'-color.svg':file+'.svg','utf8').replaceAll("currentColor","#13151c")
  fs.writeFileSync(dir+'providers/'+id+'.png',new Resvg(svg,{fitTo:{mode:'width',value:96}}).render().asPng())
}
fs.appendFileSync(dir+"licenses.txt","\nLobe Icons • https://github.com/lobehub/lobe-icons\n"+fs.readFileSync("lobe-license.txt","utf8"))
