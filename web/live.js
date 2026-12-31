import {parse} from "parse5"
let active
// HTML is parsed as text in the trusted editor. Only the isolated preview renders it.
export function mark(view){
  const src=view.state.doc.toString(),positions=[],nodes=new Map()
  function visit(n){
    const loc=n.sourceCodeLocation
    if(loc?.startTag&&!["script","style","meta","head","link","title","html","body"].includes(n.tagName)){
      const pos=loc.startTag.startOffset+n.tagName.length+1
      nodes.set(pos,{loc,tag:n.tagName,style:n.attrs.find(a=>a.name==="style")?.value||""})
      positions.push(pos)
    }
    n.childNodes?.forEach(visit)
  }
  visit(parse(src,{sourceCodeLocationInfo:true}))
  active={src,nodes}
  let prev=0,out=""
  for(const p of positions.sort((a,b)=>a-b)){
    out+=src.slice(prev,p)+' data-axon-pos="'+p+'"'
    prev=p
  }
  return out+src.slice(prev)
}
export function info(pos){
  const item=active?.nodes.get(pos)
  if(item)return {line:item.loc.startLine,tag:item.tag}
}
export function patch(v,pos,styles){
  const item=active?.nodes.get(pos)
  if(!item||active.src!==v.state.doc.toString())return false
  const span=item.loc.attrs?.style
  const el=document.createElement("div")
  el.style.cssText=item.style
  for(const [key,value] of Object.entries(styles)){
    if(!/^(background-color|color|border-radius|font-size|width|height|translate|padding|opacity|letter-spacing|box-shadow|rotate|scale|transition)$/.test(key)||typeof value!=="string"||/[;<>{}\\]|url|var\(/i.test(value))continue
    el.style.setProperty(key,value)
  }
  let suffix=""
  const motion=styles.motion
  if(["fade","rise","zoom"].includes(motion)){
    const name="axon-"+motion
    const from=motion==="rise"?"translateY(26px)":motion==="zoom"?"scale(.8)":"none"
    el.style.animation=name+" .5s ease-out both"
    if(!active.src.includes("@keyframes "+name+"{"))suffix="\n<style>@keyframes "+name+"{from{opacity:0;transform:"+from+"}to{opacity:1;transform:none}}</style>"
  }
  const insert='style="'+el.style.cssText.replaceAll("&","&amp;").replaceAll('"',"&quot;")+'"'
  const changes=[span?{from:span.startOffset,to:span.endOffset,insert}:{from:pos,insert:' '+insert}]
  if(suffix)changes.push({from:active.src.length,insert:suffix})
  v.dispatch({changes,selection:{anchor:item.loc.startOffset},scrollIntoView:true})
  return true
}
