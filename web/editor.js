import {lenses,preview,discard,apply} from "./plugins.js"
import {basicSetup} from "codemirror"
import {EditorState} from "@codemirror/state"
import {EditorView,keymap} from "@codemirror/view"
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
  ".cm-tooltip-autocomplete > ul":{maxHeight:"100px"},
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
function push(){clearTimeout(timer);Axon.save(current,view.state.doc.toString())}
function load(path, text, opts){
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
  let snippets=(opts.snippets||[]).filter(s=>s.ext===ext||s.ext==="*")
    .map(s=>snippetCompletion(s.body,{label:s.label,type:"snippet"}))
  const state=states.get(path)||EditorState.create({doc:text,extensions:[
    basicSetup,lenses(opts),mode(ext),theme,syntaxHighlighting(syntax),keymap.of([indentWithTab]),
    EditorState.tabSize.of(opts.tab||2),indentUnit.of(" ".repeat(opts.tab||2)), opts.wrap?EditorView.lineWrapping:[],
    autocompletion({activateOnTyping:opts.complete,defaultKeymap:true}),
    EditorState.languageData.of(()=>[{autocomplete:completeAnyWord},...(snippets.length?[{autocomplete:completeFromList(snippets)}]:[])]),
    EditorView.updateListener.of(u=>{
      if(u.docChanged){clearTimeout(timer);timer=setTimeout(push,180)}
      if(u.selectionSet||u.docChanged){
        const p=u.state.selection.main.head, l=u.state.doc.lineAt(p)
        Axon.position(l.number,p-l.from+1)
      }
    })
  ]})
  if(!view)view=new EditorView({state,parent:document.querySelector("#root")})
  else view.setState(state)
  const pos=state.selection.main.head, line=state.doc.lineAt(pos)
  Axon.position(line.number,pos-line.from+1)
}
function command(key,value){
  view.focus()
  const fn={undo,redo,search:openSearchPanel,left:cursorCharLeft,right:cursorCharRight,complete:startCompletion,enter:insertNewlineAndIndent}[key]
  if(fn)fn(view)
  if(key==="insert")view.dispatch(view.state.replaceSelection(value))
  if(key==="replace"){view.dispatch({changes:{from:0,to:view.state.doc.length,insert:value}});push()}
}
window.editor={load,command,discard,preview:(id,scope,src)=>preview(view,current.split(".").pop().toLowerCase(),id,scope,src),apply:id=>{if(!apply(view,id))return false;push();return true},text:()=>view.state.doc.toString(),push,forget:path=>states.delete(path)}
document.addEventListener("visibilitychange",()=>{if(document.hidden&&view)push()})
