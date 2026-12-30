import {Text} from "@codemirror/state"
import {Decoration,ViewPlugin,WidgetType,MatchDecorator} from '@codemirror/view'
import {isolateHistory} from '@codemirror/commands'

class Swatch extends WidgetType {
  constructor(color){super();this.color=color}
  eq(other){return other.color===this.color}
  toDOM(){
    const el=document.createElement("span")
    el.style.cssText="display:inline-block;width:.78em;height:.78em;margin-right:.32em;vertical-align:-.03em;border:1px solid #ffffff73;border-radius:4px"
    el.style.backgroundColor=this.color
    return el
  }
}
function decorate(matcher){
  return ViewPlugin.fromClass(class {
    constructor(view){this.decorations=matcher.createDeco(view)}
    update(change){this.decorations=matcher.updateDeco(change,this.decorations)}
  },{decorations:p=>p.decorations})
}
export function lenses(opts){
  const extensions=[]
  if(opts.todos)extensions.push(decorate(new MatchDecorator({
    regexp:/\b(TODO|BUG|FIXME)\b/g,
    decoration:m=>Decoration.mark({attributes:{style:m[0]==="TODO"?
      "color:#ffe598;background:#514129;border-radius:3px":"color:#ffb4ab;background:#532f39;border-radius:3px"}})
  })))
  if(opts.swatches)extensions.push(decorate(new MatchDecorator({
    regexp:/#(?:[\da-f]{8}|[\da-f]{6}|[\da-f]{3,4})\b/gi,
    decorate:(add,from,to,m)=>add(from,from,Decoration.widget({widget:new Swatch(m[0]),side:-1}))
  })))
  return extensions
}

// The worker has no DOM or Android interface. It receives only the declared input.
// Treat even worker output as untrusted. Never execute it in the editor.
let pending=null, cancel=null
export function discard(){
  cancel?.()
  pending=null
}
export function preview(view,ext,id,scope,source){
  discard()
  const doc=view.state.doc, selection=view.state.selection.main
  const part=scope==="selection" || (scope==="auto"&&!selection.empty)
  if(part && selection.empty){Axon.preview(id,false,"Сначала выдели фрагмент кода");return}
  const from=part?selection.from:0, to=part?selection.to:doc.length
  const program='"use strict"; self.onmessage = ({data})=>{ try { const result=(function(text, ext){\n'+source+
    '\n})(data.text,data.ext); if(typeof result!=="string") throw Error("Команда должна вернуть строку"); self.postMessage({result}) } catch(e) { self.postMessage({error:String(e)}) } }'
  const url=URL.createObjectURL(new Blob([program],{type:"text/javascript"}))
  let worker,timer,done=false
  function stop(){
    done=true
    clearTimeout(timer)
    worker?.terminate()
    URL.revokeObjectURL(url)
    cancel=null
  }
  function finish(ok,message){
    if(done)return
    stop()
    Axon.preview(id,ok,String(message).slice(0,32000))
  }
  try{
    worker=new Worker(url)
    cancel=stop
    timer=setTimeout(()=>finish(false,"Лимит выполнения 1,5 с"),1500)
    worker.onerror=e=>{e.preventDefault();finish(false,e.message||"Ошибка JavaScript")}
    worker.onmessage=({data})=>{
      if(done)return
      if(typeof data?.result!=="string")return finish(false,data?.error||"Неверный ответ")
      const result=data.result
      if(result.length>32000)return finish(false,"Результат больше 32 000 символов. Выдели меньший фрагмент.")
      if(scope!=="info"){
        if(doc.sliceString(from,to)===result)return finish(false,"Ничего не изменилось")
        const next=doc.replace(from,to,Text.of(result.split("\n")))
        if(new TextEncoder().encode(next.toString()).length>600000)return finish(false,"После замены файл превысит 600 КБ")
        pending={id,doc,from,to,result}
      }
      finish(true,result)
    }
    worker.postMessage({text:doc.sliceString(from,to),ext})
  }catch(e){finish(false,String(e))}
}
export function apply(view,id){
  const p=pending
  pending=null
  if(!p||id!==p.id||p.doc!==view.state.doc)return false
  view.dispatch({changes:{from:p.from,to:p.to,insert:p.result},annotations:isolateHistory.of("full"),scrollIntoView:true})
  return true
}
