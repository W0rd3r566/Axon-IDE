import * as Y from "yjs"
import {Awareness,encodeAwarenessUpdate,applyAwarenessUpdate} from "y-protocols/awareness"
import {yCollab} from "y-codemirror.next"
import {EditorView} from "@codemirror/view"
import {basicSetup} from "codemirror"
let doc,presence,view
function send(type,data){
  let raw=""
  for(let i=0;i<data.length;i+=8192)raw+=String.fromCharCode(...data.subarray(i,i+8192))
  Room.send(type+btoa(raw))
}
export function start(source,host,extensions){
  doc=new Y.Doc()
  presence=new Awareness(doc)
  const shared=doc.getText("source")
  if(host)shared.insert(0,source)
  doc.on("update",(update,origin)=>{if(origin!=="peer")send("D",update)})
  presence.on("update",(_,origin)=>{if(origin!=="peer")send("C",encodeAwarenessUpdate(presence,[doc.clientID]))})
  presence.setLocalStateField("user",{name:host?"Автор":"Гость",color:host?"#8db6ff":"#70e1b5",colorLight:"#70e1b526"})
  view=new EditorView({doc:shared.toString(),parent:document.querySelector("#root"),extensions:[basicSetup,EditorView.lineWrapping,extensions,yCollab(shared,presence,{undoManager:false})]})
  if(host)send("D",Y.encodeStateAsUpdate(doc))
}
export function receive(packet){
  const data=Uint8Array.from(atob(packet.slice(1)),x=>x.charCodeAt(0))
  if(packet[0]==="D")Y.applyUpdate(doc,data,"peer")
  if(packet[0]==="C")applyAwarenessUpdate(presence,data,"peer")
}
export function text(){return view.state.doc.toString()}
