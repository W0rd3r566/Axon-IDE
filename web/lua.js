import {lua, lauxlib, lualib, to_luastring, to_jsstring} from "fengari"
self.runLua=source=>{
  const L=lauxlib.luaL_newstate()
  lualib.luaL_openlibs(L)
  lua.lua_pushjsfunction(L,state=>{
    let args=[]
    const n=lua.lua_gettop(state)
    for(let i=1;i<=n;i++) args.push(to_jsstring(lauxlib.luaL_tolstring(state,i)))
    console.log(args.join("\t"))
    return 0
  })
  lua.lua_setglobal(L,to_luastring("print"))
  if(lauxlib.luaL_dostring(L,to_luastring(source))!==lua.LUA_OK)
    throw Error(to_jsstring(lua.lua_tostring(L,-1)))
}

self.debugLua=(source,breaks)=>{
  const main=lauxlib.luaL_newstate()
  lualib.luaL_openlibs(main)
  const L=lua.lua_newthread(main)
  if(lauxlib.luaL_loadstring(L,to_luastring(source))!==lua.LUA_OK)
    throw Error(to_jsstring(lua.lua_tostring(L,-1)))
  let single=!breaks.length,stop
  lua.lua_sethook(L,(state,info)=>{
    if(!single&&!breaks.includes(info.currentline))return
    const locals=[]
    for(let i=1;i<=80;i++){
      const name=lua.lua_getlocal(state,info,i)
      if(!name)break
      const key=to_jsstring(name)
      const kind=lua.lua_type(state,-1)
      const value=kind===lua.LUA_TBOOLEAN?String(lua.lua_toboolean(state,-1)):
        lua.lua_isstring(state,-1)?to_jsstring(lua.lua_tostring(state,-1)).slice(0,200):
        to_jsstring(lua.lua_typename(state,kind))
      if(!key.startsWith("("))locals.push(key+" = "+value)
      lua.lua_pop(state,1)
    }
    stop={line:info.currentline,locals}
    lua.lua_yield(state,0)
  },lua.LUA_MASKLINE,0)
  function resume(step){
    single=step
    stop=null
    const result=lua.lua_resume(L,null,0)
    if(result===lua.LUA_YIELD&&stop)postMessage({stop})
    else if(result===lua.LUA_OK)postMessage({done:true})
    else postMessage({done:true,error:to_jsstring(lua.lua_tostring(L,-1)||to_luastring("Lua error"))})
  }
  self.onmessage=e=>resume(e.data.step)
  resume(single)
}
