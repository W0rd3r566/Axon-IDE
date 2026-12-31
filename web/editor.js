import {tools,external,attach,inline,response,accept,format,beforeSave} from "./assist.js"
import {lenses,preview,discard,apply} from "./plugins.js"
import {basicSetup} from "codemirror"
import {EditorSelection,EditorState} from "@codemirror/state"
import {EditorView,keymap,Decoration,ViewPlugin} from "@codemirror/view"
import {selectNextOccurrence} from "@codemirror/search"
import {foldAll,unfoldAll} from "@codemirror/language"
import {undo,redo,cursorCharLeft,cursorCharRight,indentWithTab,insertNewlineAndIndent} from "@codemirror/commands"
import {openSearchPanel} from "@codemirror/search"
import {completeFromList,snippetCompletion,autocompletion,completeAnyWord,startCompletion} from "@codemirror/autocomplete"
import {indentUnit,StreamLanguage,HighlightStyle,syntaxHighlighting} from "@codemirror/language"
import {tags as t} from "@lezer/highlight"
import {javascript} from "@codemirror/lang-javascript"
import {html} from "@codemirror/lang-html"
import {css} from "@codemirror/lang-css"
import {json} from "@codemirror/lang-json"
import {java} from "@codemirror/lang-java"
import {python} from "@codemirror/lang-python"
import {cpp} from "@codemirror/lang-cpp"
import {rust} from "@codemirror/lang-rust"
import {sql} from "@codemirror/lang-sql"
import {markdown} from "@codemirror/lang-markdown"
import {xml} from "@codemirror/lang-xml"
import {php} from "@codemirror/lang-php"
import {kotlin,csharp,dart,scala} from "@codemirror/legacy-modes/mode/clike"
import {go} from "@codemirror/legacy-modes/mode/go"
import {shell} from "@codemirror/legacy-modes/mode/shell"
import {ruby} from "@codemirror/legacy-modes/mode/ruby"
import {lua} from "@codemirror/legacy-modes/mode/lua"
import {swift} from "@codemirror/legacy-modes/mode/swift"
import {yaml} from "@codemirror/legacy-modes/mode/yaml"
const languages={html,htm:html,css,json,java,py:python,c:cpp,h:cpp,hpp:cpp,cpp,rs:rust,sql,md:markdown,xml,svg:xml,php}
const streams={kt:kotlin,kts:kotlin,cs:csharp,dart,scala,go,sh:shell,rb:ruby,lua,swift,yml:yaml,yaml}
function mode(ext){
  if(["js","jsx","ts","tsx","mjs"].includes(ext))return javascript({typescript:ext.startsWith("t"),jsx:ext.endsWith("x")})
  if(streams[ext])return StreamLanguage.define(streams[ext])
  return languages[ext]?.()||[]
}
const rails=ViewPlugin.fromClass(class{
  constructor(v){this.draw(v)}
  update(u){if(u.docChanged||u.viewportChanged)this.draw(u.view)}
  draw(v){
    const marks=[]
    for(const {from,to} of v.visibleRanges){
      const text=v.state.sliceDoc(from,to)
      for(const m of text.matchAll(/^[ \t]+|[(){}[\]]/gm)){
        const pos=from+m.index
        const style=/^\s/.test(m[0])?"background:repeating-linear-gradient(90deg,var(--selection) 0 1px,transparent 1px "+v.state.tabSize+"ch)":"color:var(--"+({"(":"type",")":"type","[":"string","]":"string","{":"keyword","}":"keyword"})[m[0]]+")"
        marks.push(Decoration.mark({attributes:{style}}).range(pos,pos+m[0].length))
      }
    }
    this.marks=Decoration.set(marks)
  }
},{decorations:x=>x.marks})
const theme=EditorView.theme({
  "&":{background:"var(--bg)",color:"var(--fg)"},
  ".cm-gutters":{display:"var(--gutter)",backgroundColor:"var(--bg)",color:"var(--comment)",borderRight:"1px solid var(--active)"},
  ".cm-activeLine,.cm-activeLineGutter":{backgroundColor:"var(--active)"},
  ".cm-activeLineGutter":{color:"var(--type)"},
  ".cm-line":{paddingLeft:"10px"},
  ".cm-content":{caretColor:"var(--accent)"},
  ".cm-cursor":{borderLeft:"2px solid var(--accent)"},
  "&.cm-focused .cm-selectionBackground,.cm-selectionBackground":{backgroundColor:"var(--selection)"},
  ".cm-tooltip,.cm-panels":{backgroundColor:"#212936",color:"#eef1fa",border:"none"},
  ".cm-tooltip-autocomplete > ul":{maxHeight:"156px"},
  ".cm-tooltip-autocomplete > ul > li":{lineHeight:"36px",padding:"0 10px",fontSize:"15px"},
  ".cm-tooltip-autocomplete > ul > li[aria-selected]":{backgroundColor:"#354864"},
  ".cm-matchingBracket":{outline:"1px solid #829ecc"}
},{dark:true})
const syntax=HighlightStyle.define([
  {tag:[t.tagName,t.angleBracket,t.typeName,t.className],color:"var(--type)"},
  {tag:[t.keyword,t.modifier,t.controlKeyword,t.meta],color:"var(--keyword)"},
  {tag:[t.attributeName,t.propertyName,t.number,t.bool],color:"var(--arg)"},
  {tag:[t.string,t.special(t.string),t.regexp],color:"var(--string)"},
  {tag:t.function(t.variableName),color:"var(--method)"},
  {tag:t.comment,color:"var(--comment)",fontStyle:"italic"},
  {tag:t.heading,color:"var(--type)",fontWeight:"bold"}
])
let view, current, timer
const states=new Map()
function push(){clearTimeout(timer);beforeSave(view);clearTimeout(timer);Axon.save(current,view.state.doc.toString())}
function load(path, text, opts){
  document.querySelector("aside")?.remove()
  discard()
  if(view){
    push()
    states.set(current,view.state)
    if(states.size>10)states.delete(states.keys().next().value)
  }
  current=path
  const ext=path.split(".").pop().toLowerCase()
  document.body.style.setProperty("--size",opts.size+"px")
  const palette=opts.ink||[opts.black?"000000":"121519","e5e9f2","cbb0ff","85dfb6","8abaff","ffbc99","ffe0a3","8895ad","242c3c","39547c"]
  const vars=["bg","fg","keyword","string","type","arg","method","comment","active","selection"]
  vars.forEach((v,i)=>document.body.style.setProperty("--"+v,"#"+palette[i]))
  document.body.style.setProperty("--accent","#"+palette[4])
  document.body.style.setProperty("--gutter",opts.numbers===false?"none":"flex")
  document.body.style.backgroundColor="#"+palette[0]
  const alias=({jsx:"js",ts:"js",tsx:"js",mjs:"js",htm:"html",kts:"kt",hpp:"cpp",h:"c"})[ext]||ext
  let snippets=(opts.snippets||[]).filter(s=>s.ext===ext||s.ext===alias||s.ext==="*")
    .map(s=>snippetCompletion(s.body,{label:s.label,type:"snippet",boost:50,detail:s.body.endsWith(")")?"( )":s.ext}))
  const sources=[{autocomplete:external},{autocomplete:completeFromList((opts.symbols||[]).map(label=>({label,detail:"проект",boost:15})))},{autocomplete:completeAnyWord},...(snippets.length?[{autocomplete:ctx=>{
      const match=ctx.matchBefore(/[a-zA-Z_][\w.:!-]*/)
      if(!match&&!ctx.explicit)return null
      const token=match?.text||""
      const qualified=snippets.some(s=>s.label.toLowerCase().startsWith(token.toLowerCase()))
      const part=qualified?token:token.split(/[.:]/).pop()
      return {from:ctx.pos-part.length,options:snippets.filter(s=>s.label.toLowerCase().startsWith(part.toLowerCase()))}
    }}]:[])]
  const state=states.get(path)||EditorState.create({doc:text,extensions:[
    basicSetup,tools,opts.rails?rails:[],lenses(opts),mode(ext),theme,syntaxHighlighting(syntax),keymap.of([indentWithTab]),
    EditorState.tabSize.of(opts.tab||2),indentUnit.of(" ".repeat(opts.tab||2)), opts.wrap?EditorView.lineWrapping:[],
    autocompletion({activateOnTypingDelay:60,activateOnTyping:opts.complete,defaultKeymap:true}),
    EditorState.languageData.of(()=>sources),
    EditorView.updateListener.of(u=>{
      if(u.docChanged||u.viewportChanged)overview()
      if(u.docChanged){clearTimeout(timer);timer=setTimeout(()=>Axon.save(current,view.state.doc.toString()),180)}
      if(u.selectionSet||u.docChanged){
        const p=u.state.selection.main.head, l=u.state.doc.lineAt(p)
        Axon.position(l.number,p-l.from+1)
      }
    })
  ]})
  if(view){view.contentDOM.blur();view.destroy()}
  view=new EditorView({state,parent:document.querySelector("#root")})

  attach(view,{...opts,ext})
  view.contentDOM.style.fontVariantLigatures=opts.ligatures===false?"none":"common-ligatures contextual"
  const pos=state.selection.main.head, line=state.doc.lineAt(pos)
  Axon.position(line.number,pos-line.from+1)
  map.style.display=opts.map?"block":"none"
  view.dom.style.marginRight=opts.map?"34px":"0"
  if(opts.font&&!document.querySelector("#custom")){
    const sheet=document.createElement("style")
    sheet.id="custom";sheet.textContent="@font-face{font-family:UserFont;src:url('/custom.ttf')} .cm-editor .cm-scroller{font-family:UserFont,Jet,monospace!important}"
    document.head.append(sheet)
  }
  overview()
  view.requestMeasure()
  requestAnimationFrame(()=>view.requestMeasure())
}
function command(key,value){
  view.focus()
  if(key==="format"){format(view);return}
  if(key==="insert"&&/^ +$/.test(value)&&accept(view))return
  const fn={foldAll,unfoldAll,multi:selectNextOccurrence,undo,redo,search:openSearchPanel,left:cursorCharLeft,right:cursorCharRight,complete:startCompletion,enter:insertNewlineAndIndent}[key]
  if(fn)fn(view)
  if(key==="jump"){
    const anchor=view.state.doc.line(Math.min(+value,view.state.doc.lines)).from
    view.dispatch({selection:{anchor},scrollIntoView:true})
  }
  if(key==="insert")view.dispatch(view.state.replaceSelection(value))
  if(key==="replace"){view.dispatch({changes:{from:0,to:view.state.doc.length,insert:value}});push()}
}
function context(){
  const pos=view.state.selection.main.head
  return {pos,text:view.state.sliceDoc(Math.max(0,pos-2400),pos)+"<CURSOR>"+view.state.sliceDoc(pos,Math.min(view.state.doc.length,pos+600))}
}
function suggest(pos,text){
  if(view.state.selection.main.head!==pos||!text)return
  const snapshot=view.state.doc
  const bar=document.createElement("aside")
  bar.style.cssText="position:fixed;left:8px;right:8px;bottom:6px;max-height:38vh;overflow:auto;background:var(--active);border-radius:16px;padding:12px;white-space:pre-wrap;z-index:6;font:14px Jet,monospace;color:var(--string)"
  bar.textContent=text+"\n"
  for(const label of ["Вставить","Отмена"]){
    const button=document.createElement("button")
    button.textContent=label
    button.style.cssText="padding:10px 16px;margin:6px 6px 0 0;border:none;border-radius:20px;background:var(--fg);color:var(--bg)"
    button.onclick=()=>{
      if(label==="Вставить"&&snapshot===view.state.doc)view.dispatch({changes:{from:pos,insert:text},selection:{anchor:pos+text.length}})
      bar.remove();view.focus()
    }
    bar.append(button)
  }
  document.querySelector("aside")?.remove()
  document.body.append(bar)
}
window.editor={inline,response,context,suggest,measure:()=>view?.requestMeasure(),load,command,discard,preview:(id,scope,src)=>preview(view,current.split(".").pop().toLowerCase(),id,scope,src),apply:id=>{if(!apply(view,id))return false;push();return true},text:()=>view.state.doc.toString(),push,forget:path=>states.delete(path)}
document.addEventListener("visibilitychange",()=>{if(document.hidden&&view)push()})

// Keep the overview outside the editable DOM. Drawing is bounded by the canvas height.
const map=document.createElement("canvas")
Object.assign(map.style,{position:"fixed",right:0,top:0,width:"34px",height:"100%",touchAction:"none",display:"none",zIndex:3})
document.body.append(map)
let frame
function overview(){
  if(frame||!view||map.style.display==="none")return
  frame=requestAnimationFrame(()=>{
    frame=0
    const doc=view.state.doc, h=map.height=Math.max(1,map.clientHeight), w=map.width=34
    const ctx=map.getContext("2d"), css=getComputedStyle(document.body)
    ctx.fillStyle=css.getPropertyValue("--bg");ctx.fillRect(0,0,w,h)
    const stride=Math.max(1,Math.ceil(doc.lines/(h/2))), step=Math.min(3,h*stride/doc.lines)
    ctx.fillStyle=css.getPropertyValue("--comment")
    for(let i=1;i<=doc.lines;i+=stride){
      const str=doc.line(i).text.slice(0,82)
      ctx.fillRect(str.search(/\S/)*.5,(i-1)/stride*step,str.trim().length*.5,1)
    }
    const a=doc.lineAt(view.viewport.from).number,b=doc.lineAt(view.viewport.to).number
    ctx.globalAlpha=.32;ctx.fillStyle=css.getPropertyValue("--type")
    ctx.fillRect(0,(a-1)/stride*step,w,(b-a+1)/stride*step)
    map.linesPerPixel=stride/step
  })
}
function navigate(e){
  if(view)command("jump",String(Math.max(1,1+Math.floor(e.offsetY*map.linesPerPixel))))
}
map.onpointerdown=e=>{map.setPointerCapture(e.pointerId);navigate(e)}
map.onpointermove=e=>{if(map.hasPointerCapture(e.pointerId))navigate(e)}
window.addEventListener("resize",overview)

import {mark,info,patch} from "./live.js"
import * as shared from "./together.js"
window.studio={
  mark:()=>mark(view),info,
  patch:(pos,styles)=>{if(!patch(view,pos,styles))return false;push();return true},
  start:(src,host,ext)=>{
    const vars={bg:"#10131a",fg:"#e5ebfa",keyword:"#cdb6ff",string:"#82f6c1",type:"#adc6ff",arg:"#f5b889",method:"#fae29c",comment:"#8e99b2",active:"#202839",selection:"#345479",gutter:"flex"}
    for(const [k,v] of Object.entries(vars))document.body.style.setProperty("--"+k,v)
    shared.start(src,host,[mode(ext),theme,syntaxHighlighting(syntax)])
  },receive:shared.receive,text:shared.text
}
