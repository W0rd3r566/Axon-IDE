import {EditorView,Decoration,WidgetType,keymap} from "@codemirror/view"
import {StateEffect,StateField,Prec} from "@codemirror/state"
import {syntaxTree,indentRange} from "@codemirror/language"
import {linter} from "@codemirror/lint"
import {closeCompletion} from "@codemirror/autocomplete"

let sequence=0, serial=0, timer, zoom, active, config, pending=new Map()
const offer=StateEffect.define()
class Ghost extends WidgetType {
  constructor(text){super();this.text=text}
  toDOM(){
    const node=document.createElement("span")
    node.style.cssText="opacity:.58;font-style:italic;color:var(--type);white-space:pre"
    node.textContent=this.text
    return node
  }
}
const ghost=StateField.define({
  create:()=>"",
  update(value,tr){
    if(tr.docChanged||tr.selection)value=""
    for(const e of tr.effects)if(e.is(offer))value=e.value
    return value
  },
  provide:f=>EditorView.decorations.compute([f,"selection"],state=>{
    const value=state.field(f)
    return value?Decoration.set([Decoration.widget({widget:new Ghost(value),side:1}).range(state.selection.main.head)]):Decoration.none
  })
})
export function accept(v){
  const text=v.state.field(ghost,false)
  if(!text)return false
  v.dispatch(v.state.replaceSelection(text))
  return true
}
function reset(){
  serial++;clearTimeout(timer)
  for(const resolve of pending.values())resolve([])
  pending.clear()
}
export function attach(v,opts){reset();active=v;config=opts}
export function response(id,items){
  if(pending.has(id)){pending.get(id)(items);pending.delete(id)}
}
export function inline(id,text){
  if(id!==serial||!text||!active)return
  closeCompletion(active)
  active.dispatch({effects:offer.of(text.split(/\r?\n/)[0].slice(0,240))})
}
export function format(v){
  if(v.state.doc.length>100000)return
  if(["json","js","ts","jsx","tsx","html","htm","css","java","cpp","c","rs","xml","php"].includes(config.ext)){
    const changes=indentRange(v.state,0,v.state.doc.length)
    if(!changes.empty)v.dispatch({changes})
  }
}
export function beforeSave(v){if(config?.format)format(v)}
export function external(ctx){
  if(!config?.lsp||ctx.state.doc.length>150000||!window.Axon?.language)return null
  const match=ctx.matchBefore(/[\w$]*/)
  if(!ctx.explicit&&!match?.text&&ctx.state.sliceDoc(Math.max(0,ctx.pos-1),ctx.pos)!==".")return null
  const id=++sequence,line=ctx.state.doc.lineAt(ctx.pos)
  const data=new Promise(resolve=>{
    pending.set(id,resolve)
    setTimeout(()=>response(id,[]),4000)
  })
  Axon.language(id,ctx.state.doc.toString(),line.number-1,ctx.pos-line.from)
  return data.then(items=>items.length?{from:match?.from??ctx.pos,options:items.map(label=>({label,boost:65,detail:"LSP"}))}:null)
}
export const tools=[
  ghost,Prec.highest(keymap.of([{key:"Tab",run:accept},{key:"Escape",run:v=>{
    if(!v.state.field(ghost))return false
    v.dispatch({effects:offer.of("")});return true
  }}])),
  linter(v=>{
    const diagnostics=[]
    syntaxTree(v.state).iterate({enter(n){
      if(n.type.isError&&diagnostics.length<50){
        const from=Math.min(n.from,Math.max(0,v.state.doc.length-1))
        diagnostics.push({from,to:Math.min(v.state.doc.length,Math.max(from+1,n.to)),severity:"error",message:"Проверь синтаксис в строке "+v.state.doc.lineAt(from).number})
      }
    }})
    return diagnostics
  },{delay:650}),
  EditorView.updateListener.of(u=>{
    if(!u.docChanged&&!u.selectionSet)return
    reset()
    if(!u.docChanged||!u.transactions.some(t=>t.isUserEvent("input.type")))return
    const v=u.view
    timer=setTimeout(()=>{
      if(active!==v||!config?.copilot||!window.Axon?.predict||!v.hasFocus||!v.state.selection.main.empty)return
      const pos=v.state.selection.main.head
      if(!pos||v.state.doc.lineAt(pos).to!==pos)return
      Axon.predict(++serial,v.state.sliceDoc(Math.max(0,pos-1600),pos),v.state.sliceDoc(pos,Math.min(v.state.doc.length,pos+400)))
    },1200)
  }),
  EditorView.domEventHandlers({
    touchstart(e){if(e.touches.length===2)zoom=[distance(e),parseInt(document.body.style.getPropertyValue("--size"))]},
    touchmove(e,v){
      if(e.touches.length!==2||!zoom||!zoom[0])return false
      if(e.cancelable)e.preventDefault()
      const size=Math.max(10,Math.min(32,Math.round(zoom[1]*distance(e)/zoom[0])))
      document.body.style.setProperty("--size",size+"px");v.requestMeasure()
      return true
    },
    touchend(){zoom=null}
  })
]
function distance(e){let [a,b]=e.touches;return Math.hypot(a.clientX-b.clientX,a.clientY-b.clientY)}
