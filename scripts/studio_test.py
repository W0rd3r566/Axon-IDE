"""Run after the web build. No network, accounts or real credentials."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

assets = Path('app/src/main/assets')
errors = []
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROMIUM"))
    def new():
        p = browser.new_page(viewport={"width":390, "height":660}, is_mobile=True,has_touch=True)
        p.route('https://editor.axon.invalid/**', lambda r:r.fulfill(path=assets/r.request.url.split(".invalid/")[1]))
        p.on("pageerror", lambda e:errors.append(str(e)))
        p.goto("https://editor.axon.invalid/editor.html")
        p.evaluate("window.Axon={save(){},position(){}};window.q=[];window.Room={send:s=>q.push(s)}")
        return p
    p = new()
    html = '<!doctype html>\n<section><button style="color: red">Счёт</button></section>'
    p.evaluate("src=>editor.load('index.html',src,{size:15})",html)
    marked = p.evaluate("studio.mark()")
    assert p.evaluate("editor.text()")==html
    pos = html.index("<button")+7
    assert f'data-axon-pos="{pos}"' in marked
    assert p.evaluate("pos=>studio.info(pos)",pos)==dict(line=2,tag="button")
    assert p.evaluate("pos=>studio.patch(pos,{'background-color':'#adc6ff','border-radius':'15px','translate':'18px 4px','motion':'rise'})",pos)
    changed=p.evaluate("editor.text()")
    assert '@keyframes axon-rise' in changed
    assert "color: red" in changed and "border-radius: 15px" in changed and "data-axon" not in changed
    assert not p.evaluate("pos=>studio.patch(pos,{color:'red'})",pos)
    p.evaluate("editor.command('undo')")
    assert p.evaluate("editor.text()")==html
    p.close()
    print("Live OK")
    a,b=new(),new()
    a.evaluate("studio.start('print(1)',true,'py')")
    b.evaluate("studio.start('',false,'py')")
    def exchange():
        for source,target in ((a,b),(b,a)):
            for packet in source.evaluate("q.splice(0)"):
                target.evaluate("p=>studio.receive(p)",packet)
    exchange()
    assert b.evaluate("studio.text()")=="print(1)"
    for peer,part in ((a,"ABC"),(b,"xyz")):
        peer.locator('.cm-line').first.tap()
        peer.keyboard.press('End')
        peer.keyboard.type(part)
    for i in range(3):
        exchange()
    text=a.evaluate("studio.text()")
    assert text==b.evaluate("studio.text()") and "ABC" in text and "xyz" in text, text
    assert not errors,errors
    print("Together OK",text)
    browser.close()
