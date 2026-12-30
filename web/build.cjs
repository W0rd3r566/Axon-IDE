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
