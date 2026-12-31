const emit=postMessage.bind(self)
let remaining=500
function output(...values){
  if(remaining-->0)emit({text:values.map(v=>{
    if(typeof v==="object")try{return JSON.stringify(v)}catch{}
    return String(v)
  }).join(" ").slice(0,2000)})
}
console.log=console.error=console.warn=console.info=output
self.onmessage=async({data:{ext,source,breaks}})=>{
  try{
    if(ext==="py"){
      importScripts("generated/skulpt.min.js","generated/skulpt-stdlib.js")
      Sk.configure({__future__:Sk.python3,execLimit:6000,
        output:s=>output(s.replace(/\n$/,"")),
        inputfun:()=>{throw Error("input() пока не поддерживается")},
        read:file=>{
          const text=Sk.builtinFiles.files[file]
          if(text==null)throw Error("Нет модуля "+file)
          return text
        }})
      await Sk.misceval.asyncToPromise(()=>Sk.importMainWithBody("<stdin>",false,source,true))
    }else if(ext==="lua"){
      importScripts("generated/lua.js")
      if(breaks)return debugLua(source,breaks)
      runLua(source)
    }else await new (Object.getPrototypeOf(async()=>{}).constructor)(source)()
    emit({done:true})
  }catch(e){emit({error:String(e),done:true})}
}
