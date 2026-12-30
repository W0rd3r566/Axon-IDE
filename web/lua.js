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
