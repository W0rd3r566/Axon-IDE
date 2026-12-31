"""Run from the repository root after npm run build in web/. Requires Playwright with Chromium."""
from playwright.sync_api import sync_playwright
import json, pathlib, os
d=pathlib.Path('app/src/main/assets')
snips=sum([json.load(open(f)).get('snippets',[]) for f in (d/'extensions').glob('*.json')],[])
with sync_playwright() as pw:
    b=pw.chromium.launch(executable_path=os.getenv('CHROMIUM'))
    p=b.new_page(viewport={'width':370,'height':520},has_touch=True,is_mobile=True,user_agent='Mozilla/5.0 (Linux; Android 17; Pixel 9a Build/TEST; wv) AppleWebKit/537.36 Chrome/145.0.0.0 Mobile Safari/537.36')
    errors=[]
    p.on('pageerror',lambda e: errors.append(str(e)))
    p.route("https://editor.axon.invalid/**",lambda r:r.fulfill(path=d/r.request.url.split('.invalid/')[1]))
    p.goto("https://editor.axon.invalid/editor.html")
    p.evaluate("window.Axon={save(){},position(){}}")
    for ext,pr,word in [('py','pr','print'),('kt','pri','println'),('js','con','console.log'),('cpp','pr','printf'),('java','Sys','System.out.println'),('go','fmt','fmt.Println'),('rs','pri','println!'),('ts','cons','console.log')]:
        p.evaluate("([ext,snippets])=>editor.load('main.'+ext,'',{size:14,rails:true,map:true,snippets,complete:true,numbers:true,wrap:true,tab:2})",[ext,snips])
        p.locator('.cm-content').tap()
        p.keyboard.type(pr,delay=70)
        p.wait_for_timeout(350)
        print(ext,p.locator('.cm-tooltip-autocomplete li').all_text_contents()[:5],flush=True)
        p.locator('.cm-tooltip-autocomplete li').filter(has_text=word).first.tap(timeout=1300)
        p.wait_for_timeout(120)
        assert p.evaluate("editor.text()")==word+"()"
    p.evaluate("editor.load('main.py','old',{size:14})")
    assert p.evaluate("editor.text()")=="print()"
    p.reload()
    p.evaluate('window.Axon={save(){},position(){}}')
    src='def greet(name):\n    print("Привет", name)\n\ngreet("Axon")\n'
    def load(path,value):
        p.evaluate("([path,value,snippets])=>editor.load(path,value,{size:15,rails:true,map:true,snippets,complete:true,numbers:true,wrap:true,tab:2,swatches:true,todos:true})",[path,value,snips])
        p.wait_for_timeout(120)
    load('main.py',src)
    assert p.locator('.cm-line').count()==5
    p.set_viewport_size(dict(width=350,height=255))
    p.wait_for_timeout(230)
    p.evaluate("editor.command('jump','2')")
    assert p.evaluate('editor.context().pos')==17
    p.evaluate('editor.suggest(17,"    # TODO: функция\\n")')
    p.get_by_text('Вставить',exact=True).tap()
    assert 'TODO' in p.evaluate("editor.text()")
    p.evaluate("editor.command('undo')")
    assert p.evaluate('editor.text()')==src
    p.evaluate("editor.command('foldAll')")
    assert p.locator('.cm-foldPlaceholder').count()
    p.evaluate("editor.command('unfoldAll')")
    p.evaluate("editor.command('search')")
    assert p.locator('.cm-panel.cm-search').count()
    load('x.kt','fun main() {\n  println("Hello")\n}')
    load('a.html','<html>\n   <style>body{color:#abcdff;}</style>\n</html>')
    load('main.py','')
    assert p.evaluate('editor.text()')==src
    load('a.js','let a = 1;\n'*13000)
    p.evaluate('editor.command("jump","12900")')
    p.wait_for_timeout(350)
    assert not errors,errors

    p.reload()
    p.evaluate("window.Axon={save(){},position(){}}")
    p.evaluate("""()=>{
     Axon.language=(id,text,row,col)=>setTimeout(()=>editor.response(id,['projectResult']),10)
     Axon.predict=(id,l,r)=>setTimeout(()=>editor.inline(id,"icted"),10)
     editor.load("remote.py","",{size:14,tab:4,complete:true,lsp:true,copilot:true,symbols:["projectThing"]})
    }""")
    p.locator('.cm-content').tap()
    p.keyboard.type("proj",delay=85)
    p.wait_for_timeout(450)
    ls=p.locator('.cm-tooltip-autocomplete li').all_text_contents()
    print(ls[:4])
    assert any('projectThing' in x for x in ls) and any('projectResult' in x for x in ls)
    p.wait_for_timeout(1300)
    p.keyboard.press("Tab")
    print(p.evaluate("editor.text()"))
    assert p.evaluate("editor.text()")=="projicted"
    p.evaluate("""editor.load('format.js','function plus(){\\nreturn 1;\\n}',{size:14,tab:2,format:true})""")
    p.evaluate("editor.push()")
    print(p.evaluate('editor.text()'))
    assert '  return' in p.evaluate('editor.text()')
    p.evaluate("editor.command('replace','const = ;')")
    p.wait_for_timeout(1200)
    assert p.locator('.cm-lintRange-error').count()>0
    assert not errors,errors


    p.goto('https://editor.axon.invalid/run.html')
    p.evaluate("execute('lua','local x = 2\\nx=x+3\\nprint(x)',[2])")
    p.get_by_text('Шаг',exact=True).wait_for(timeout=4000)
    assert 'x = 2' in p.locator('body').inner_text()
    p.get_by_text('Шаг',exact=True).click()
    p.get_by_text('Продолжить').wait_for()
    assert 'x = 5' in p.locator('body').inner_text()
    p.get_by_text('Продолжить').click()
    p.get_by_text('Готово').wait_for(timeout=4000)
    assert not errors,errors
    print('ok')
