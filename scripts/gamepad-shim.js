(function(){
  if (window.__gh3pad) return;
  var buttons = [];
  for (var i = 0; i < 17; i++) buttons.push({ pressed: false, touched: false, value: 0 });
  var pad = {
    id: 'Xbox 360 Controller (STANDARD GAMEPAD Vendor: 045e Product: 028e)',
    index: 0, connected: true, mapping: 'standard',
    axes: [0, 0, 0, 0], buttons: buttons, timestamp: 0, vibrationActuator: null
  };
  var realGet = navigator.getGamepads ? navigator.getGamepads.bind(navigator) : function () { return []; };
  navigator.getGamepads = function () {
    var list = [], real;
    try { real = realGet() || []; } catch (e) { real = []; }
    for (var i = 0; i < real.length; i++) list.push(real[i] || null);
    var slot = 0;
    while (slot < list.length && list[slot]) slot++;
    pad.index = slot;
    pad.timestamp = performance.now();
    list[slot] = pad;
    return list;
  };
  function announce() {
    var e = new Event('gamepadconnected');
    e.gamepad = pad;
    window.dispatchEvent(e);
  }
  var announced = 0;
  var keysDown = {};
  window.__gh3pad = {
    // Teclado virtual (botões de guitarra na tela): key('1','Digit1',49,true|false)
    key: function (key, code, keyCode, down) {
      if (!!keysDown[code] === down) return;
      keysDown[code] = down;
      var t = document.activeElement || document.body;
      var e = new KeyboardEvent(down ? 'keydown' : 'keyup', {
        key: key, code: code, keyCode: keyCode, which: keyCode, bubbles: true, cancelable: true, composed: true
      });
      t.dispatchEvent(e);
    },
    press: function (b, ms) {
      if (announced < 2) { announce(); announced++; }
      var btn = buttons[b];
      btn.pressed = true; btn.touched = true; btn.value = 1;
      pad.timestamp = performance.now();
      setTimeout(function () {
        btn.pressed = false; btn.touched = false; btn.value = 0;
        pad.timestamp = performance.now();
      }, ms || 200);
    }
  };
  announce(); announced = 1;
})();
