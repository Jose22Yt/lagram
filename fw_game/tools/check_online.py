"""Two real game clients on a temporary WebSocket room. Requires Chromium and Playwright."""
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from functools import partial
from threading import Thread
from pathlib import Path
from shutil import which
from subprocess import Popen, PIPE
from urllib.parse import urlsplit

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1]
CLIENT = ROOT / "client"


def serve(route):
    path = CLIENT / urlsplit(route.request.url).path.lstrip("/")
    if CLIENT not in path.resolve().parents or not path.is_file():
        return route.abort()
    if path.name == "main.js":
        return route.fulfill(content_type="application/javascript", body=path.read_text() +
                             "\nObject.assign(window,{state,net,renderer});")
    route.fulfill(path=path)


def check(port, http_port):
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=which("chromium"))
        pages = [browser.new_page(viewport={"width": 850, "height": 420}) for _ in range(2)]
        errors = []
        for i, page in enumerate(pages):
            page.set_default_timeout(6000)
            page.on("pageerror", lambda e: errors.append(str(e)))
            page.route("**/main.js*", serve)
            page.goto(f"http://127.0.0.1:{http_port}/index.html?lang={'en' if i else 'es'}&me={1+i}&peer={2-i}&ws=ws://127.0.0.1:{port}/ws")
        for page in pages:
            page.wait_for_function("window.state?.partnerOnline")
            page.locator("#btn-ready").click()
        for page in pages:
            page.wait_for_function("state.phase === 'playing'")
            page.keyboard.down("ArrowRight")
        for page in pages:
            page.wait_for_function("state.remoteTarget?.vx > 0")
        for page in pages:
            page.keyboard.up("ArrowRight")
        for page in pages:
            page.wait_for_function("Math.abs(state.remoteTarget?.vx) < .05")
        attempt = pages[0].evaluate("state.lastAttemptId")
        for i, (preset, labels) in enumerate([("keep_going", ("Continúa", "Continue")), ("push_box", ("Empuja la caja", "Push the box"))]):
            sender = pages[i]
            sender.locator("#btn-quick-chat").click()
            assert sender.locator(".qc-item").count() == 16
            sender.locator(f'[data-preset="{preset}"]').click()
            role = sender.evaluate("state.myRole")
            for page, text in zip(pages, labels):
                page.wait_for_function(f"renderer.bubbles.{role}?.text === '{text}'")
        pages[0].evaluate("state.extendedChat=false")
        pages[0].locator("#btn-quick-chat").click()
        assert pages[0].locator(".qc-item").count() == 10
        assert pages[0].locator('[data-preset="keep_going"]').is_visible()
        pages[0].locator("#btn-qc-close").click()
        pages[0].evaluate("state.extendedChat=true")
        pages[1].evaluate("window.socket=net.ws;__fwMini(true)")
        pages[0].keyboard.down("ArrowRight")
        pages[1].wait_for_function("state.remoteTarget?.vx>0")
        pages[0].keyboard.up("ArrowRight")
        pages[1].wait_for_function("Math.abs(state.remoteTarget?.vx)<.05")
        assert pages[1].evaluate("net.ws===socket && net.connected && renderer.mini")
        pages[1].evaluate("net.ws.close()")
        pages[0].wait_for_function("!state.partnerOnline")
        for page in pages:
            page.wait_for_function("state.partnerOnline && state.serverConnected && state.remoteTarget")
            assert page.evaluate("state.lastAttemptId") == attempt
        pages[1].evaluate("__fwMini(false)")
        assert pages[1].evaluate("net.ws!==socket && !renderer.mini")
        for page in pages:
            page.evaluate("""() => {
                const {players,plates}=state.world, p=players[state.myRole];
                p.x=plates[0].x;
                p.y=plates[0].y-.4;
                p.vx=p.vy=0;
            }""")
        for page in pages:
            page.wait_for_function("state.world.plates[0].remoteActive && state.world.plates[0].localActive")
        # Place the players at their respective doors. Physics and the network handle completion.
        for page in pages:
            page.evaluate("""() => {
                const {players,gates}=state.world, p=players[state.myRole];
                [p.x,p.y]=gates[state.myRole];
                p.vx=p.vy=0;
            }""")
            if page == pages[0]:
                pages[1].wait_for_function("!state.world.plates[0].remoteActive && state.world.plates[0].active")
        for page in pages:
            page.wait_for_selector("#btn-next-level")
        stats = pages[1].locator("#victory-stats").inner_text()
        pages[1].reload()
        pages[1].wait_for_selector("#btn-next-level")
        assert pages[1].locator("#victory-stats").inner_text() == stats
        pages[0].locator("#btn-next-level").click()
        for page in pages:
            page.wait_for_function("state.levelNum===2 && state.remoteTarget && state.phase==='playing'")
            assert page.evaluate("state.lastAttemptId") == attempt + 1
            assert not page.locator("#overlay-victory").is_visible()
            assert page.evaluate("""() => {
                const old = state.lastAttemptId - 1;
                net.handlers.onMessage({type:'quick_chat',attemptId:old,role:'fire',text:'late'});
                net.handlers.onMessage({type:'movable_state',attemptId:old,id:state.world.movables[0]?.id,
                    x:100,y:100,vx:0,vy:0});
                const w = state.world, before = JSON.stringify([w.plates,w.levers,w.diamonds,w.fireCount]);
                net.handlers.onMessage({type:'plate_updated',id:w.plates[0]?.id,active:true,attemptId:old});
                net.handlers.onMessage({type:'lever_updated',id:w.levers[0]?.id,active:true,attemptId:old});
                net.handlers.onMessage({type:'diamond_collected',id:w.diamonds[0]?.id,fireCount:99,attemptId:old});
                return before === JSON.stringify([w.plates,w.levers,w.diamonds,w.fireCount]) &&
                    !renderer.bubbles.fire && !renderer.bubbles.water &&
                    ![...state.movableTargets.values()].some(m=>m.x===100);
            }""")
        replacement = browser.new_page()
        replacement.route("**/main.js*", serve)
        replacement.goto(pages[1].url)
        pages[1].wait_for_function("net.disposed && !state.serverConnected")
        replacement.wait_for_function("window.state?.levelNum === 2 && state.partnerOnline", timeout=6000)
        assert not errors, errors
        browser.close()
        print("Two clients: movement, stop, reconnect, gates and next level passed")


if __name__ == "__main__":
    script = """import {createFwServer} from './server/src/server.mjs';
        const srv=createFwServer({port:0,dbPath:':memory:'});
        console.log((await srv.start()).port);"""
    with Popen(["node", "--input-type=module", "-e", script], cwd=ROOT, stdout=PIPE, text=True) as srv:
        try:
            with ThreadingHTTPServer(("127.0.0.1", 0), partial(SimpleHTTPRequestHandler, directory=CLIENT)) as http:
                Thread(target=http.serve_forever, daemon=True).start()
                try:
                    check(int(srv.stdout.readline()), http.server_port)
                finally:
                    http.shutdown()
        finally:
            srv.terminate()
