"""Run with Python Playwright and Chromium. Virtual vsync measures work, not real FPS."""
from pathlib import Path
from shutil import which
from urllib.parse import urlsplit

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1] / "client"


def serve(route):
    asset = ROOT / urlsplit(route.request.url).path.lstrip("/")
    if ROOT not in asset.resolve().parents or not asset.is_file():
        return route.abort()
    if asset.name == "main.js":
        return route.fulfill(content_type="application/javascript", body=asset.read_text() +
                             "\nObject.assign(window,{state,renderer,net,loadLevel,controls,sfx});")
    route.fulfill(path=asset)


CLOCK = """
window.LagramFwBridge = {minimizeGame: () => window.__fwMini(true), closeGame: () => { window.didClose = true; }, getContextInfo: () => JSON.stringify({
  myUserId:1, peerUserId:2, myName:'Lucas', peerName:'María'
})};
let frames = new Map(), id = 0, t = 0;
window.requestAnimationFrame = f => { frames.set(++id,f); return id; };
window.cancelAnimationFrame = i => frames.delete(i);
performance.now = () => t;
window.advance = (hz,s) => {
  let calls = 0;
  window.draws = window.builds = 0;
  for (let i=0; i<hz*s; i++) {
    t += 1000/hz;
    const pending = [...frames.values()];
    frames.clear();
    for (const cb of pending) { calls++; cb(t); }
  }
  return [calls,draws,builds];
};
"""

with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=which("chromium"))
    page = browser.new_page(viewport={"width": 800, "height": 360}, device_scale_factor=2)
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.route("**/*", serve)
    page.add_init_script(CLOCK)
    page.goto("http://localhost:8319/index.html")
    page.wait_for_function("window.state?.world != null", polling=50)
    js = page.evaluate
    js("""() => {
      for (const [method,key] of [['render','draws'],['_buildTerrainCache','builds']]) {
        const original = renderer[method];
        renderer[method] = function(...args) { window[key]++; return original.apply(this,args); };
      }
    }""")
    assert js("advance(120,2)")[1:] == [1, 1]
    assert js("advance(120,2)") == [0, 0, 0]
    js("document.getElementById('btn-practice').click();advance(90,3)")
    assert js("advance(120,3)")[1] <= 31
    stationary = js("""() => {
      const q = state.world.players.water;
      let n = 0;
      for (let i=0;i<5;i++) {
        net.handlers.onMessage({...q,type:'player_state',role:'water',seq:i+1});
        n += advance(120,.9)[1];
      }
      return n;
    }""")
    assert 40 <= stationary <= 46, stationary
    stationary_objects = js("""() => {
      const m = state.world.movables[0];
      let draws = 0;
      for (let i=0; i<5; i++) {
        net.handlers.onMessage({...m, type:'movable_state', vx:0, vy:0});
        draws += advance(120,.9)[1];
      }
      return draws;
    }""")
    assert 40 <= stationary_objects <= 46, stationary_objects
    # A stationary player must not throttle a moving body to the 900 ms heartbeat.
    packets = js("""() => {
      const sent = [], m = state.world.movables[0];
      net.ws = {readyState:WebSocket.OPEN, bufferedAmount:0, send: s=>sent.push(JSON.parse(s))};
      state.serverConnected = true;
      state.movableTargets.clear();
      const y = m.y;
      m.y -= 2;
      advance(60, .6);
      const updates = sent.filter(p=>p.type==='movable_state' && p.id===m.id);
      net.ws = null;
      state.serverConnected = false;
      return [updates.length, updates.some(p=>p.vy>0), updates.at(-1)?.vy, Math.abs(y-m.y)];
    }""")
    assert 3 <= packets[0] <= 13 and packets[1] and packets[2] == 0 and packets[3] < .01, packets
    # Each run must start on safe ground. A continuous run reaches the first
    # hazard and the real-time respawn timer can reset input mid virtual frame.
    for hz in (60, 90, 120, 144):
        js("loadLevel(1);advance(60,.2)")
        page.keyboard.down("ArrowRight")
        count = js(f"advance({hz},2)")[1]
        assert js("!state.world.players[state.myRole].dead && controls.getInput().right"), hz
        assert 118 <= count <= 122, (hz, count)
        page.keyboard.up("ArrowRight")
    js("loadLevel(1);advance(60,.2);__fwThermal(false,true)")
    page.keyboard.down("ArrowRight")
    assert 118 <= js("advance(120,2)")[1] <= 122
    assert js("renderer.view.dpr") <= 1.25
    page.keyboard.up("ArrowRight")
    js("__fwThermal(true)")
    page.keyboard.down("ArrowLeft")
    assert 58 <= js("advance(120,2)")[1] <= 62
    assert js("renderer.view.dpr") <= 1
    js("__fwThermal(false);advance(60,1)")
    assert js("__fwOnPause();dispatchEvent(new Event('online'));advance(120,1)") == [0,0,0]
    assert js("__fwOnResume();advance(60,1)")[2] == 0
    page.keyboard.up("ArrowLeft")
    page.keyboard.down("ArrowRight")
    js("window.sameWorld=state.world; window.oldZoom=renderer.getZoom(); document.getElementById('btn-mini').click()")
    page.set_viewport_size({"width":188,"height":188})
    js("dispatchEvent(new Event('resize'));advance(60,.2)")
    assert js("renderer.mini && renderer.view.padTop===0 && renderer.view.dpr===1 && sfx.paused")
    assert js("!controls.getInput().right && !net.paused && !net.disposed")
    assert js("advance(120,1)")[1] <= 16
    assert js("advance(120,2)")[1] <= 9
    assert js("__fwOnPause();advance(120,1)") == [0,0,0]
    js("__fwOnResume();__fwMini(false);advance(60,.3)")
    assert js("state.world===sameWorld && renderer.getZoom()===oldZoom && !sfx.paused")
    page.keyboard.up("ArrowRight")
    for width, height in [(320,640), (540,300), (568,320), (740,360), (360,760), (412,915), (844,390), (1280,800)]:
        page.set_viewport_size({"width": width, "height": height})
        js("dispatchEvent(new Event('resize'));advance(60,1)")
        page.wait_for_timeout(200)
        assert js("advance(60,1)")[2] == 0
        assert js("""() => [...document.querySelectorAll('.hud-top button')].every(btn=>{
          const r=btn.getBoundingClientRect();
          return r.left>=0 && r.right<=innerWidth && btn.contains(document.elementFromPoint(
            r.left+r.width/2, r.top+r.height/2));
        })"""), width
        assert js("renderer.canvas.getContext('2d').getImageData(0,0,1,1).data[2] > 0")
    assert js("""() => {
      let pings = 0;
      net.ctx.serverUrl = "ws://localhost:8319";
      net.ws = {readyState: WebSocket.OPEN, send: s => { if (s === "ping") pings++; }};
      dispatchEvent(new Event("online"));
      net.ws = null;
      return pings;
    }""") == 1
    js("document.getElementById('btn-levels').click();advance(60,1)")
    assert js("advance(60,1)") == [0,0,0]
    assert js("__fwHandleBack();advance(60,1)")[1] > 0
    js("""() => {
      for (const level of state.levels) { loadLevel(level.n); advance(60,.05); }
    }""")
    js("loadLevel(1);renderer.setZoom(2.4,true);advance(60,2)")
    assert js("renderer.cam.manualPanX===0 && renderer.cam.manualPanY===0")
    assert js("""() => {
        const left=document.getElementById('btn-left'),right=document.getElementById('btn-right');
        const a=left.getBoundingClientRect(),b=right.getBoundingClientRect();
        const emit=(type,x)=>left.dispatchEvent(new PointerEvent(type,
            {pointerId:1,bubbles:true,clientX:x,clientY:a.top+30}));
        emit('pointerdown',a.left+30);
        emit('pointermove',(a.right+b.left)/2+1);
        if(!controls.getInput().left) return false;
        emit('pointermove',b.left+30);
        if(!controls.getInput().right) return false;
        emit('pointercancel',b.left+30);
        return !controls.getInput().right;
    }""")
    js("document.getElementById('btn-back').click()")
    assert js("window.didClose && net.disposed && sfx.ctx===null && renderer.terrainCache===null")
    assert js("__fwBeforeClose();__fwOnResume();advance(120,1)") == [0,0,0]
    assert not errors, errors
    print("Passed cadence, thermal, lifecycle, HUD, rotation and", js("state.levels.length"), "levels")
    browser.close()
