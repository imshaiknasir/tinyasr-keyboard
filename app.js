const $ = selector => document.querySelector(selector)
const dialog = $('dialog')
document.querySelectorAll('.get').forEach(b => b.onclick = () => dialog.showModal())
$('.close').onclick = () => dialog.close()
dialog.onclick = e => {
  const r = dialog.getBoundingClientRect()
  if (e.target === dialog && (e.clientX < r.left || e.clientX > r.right ||
    e.clientY < r.top || e.clientY > r.bottom)) dialog.close()
}

const frames = [
  ['idle','Tap the microphone',900],
  ['voice0','Let’s',720],
  ['voice1','Let’s meet',720],
  ['voice2','Let’s meet at six',1450],
  ['select','Select “six” in the draft',1400],
  ['edited','Replace “six” with “seven”',1500],
  ['review','Review the edited draft',1600],
  ['inserted','Inserted “Let’s meet at seven.”',0]
]
const img = $('.capture img'), range = $('input'), play = $('.play'), cue = $('.cue')
let step = 3, timer = null, poster = true
function show(i) {
  step = i
  const [file, text] = frames[i]
  img.src = 'assets/' + file + '.png'
  img.alt = 'Hex+ Android keyboard. ' + text
  cue.textContent = poster ? 'Sample dictation · Edited screenshots' : text
  range.value = i
  range.setAttribute('aria-valuetext',text)
  $('output').value = (i+1)+' / 8'
  document.querySelectorAll('.wave i').forEach((bar,n) => bar.classList.toggle('future',n>i/7*58))
}
show(3)
function stop() {
  clearTimeout(timer)
  timer = null
  play.classList.remove('on')
  $('.play span').textContent = poster ? 'Play demo' : step === 7 ? 'Replay' : 'Resume'
}
function schedule() {
  if (step === frames.length-1) return stop()
  timer = setTimeout(() => {show(step+1); schedule()},frames[step][2])
}
play.onclick = () => {
  if (timer !== null) return stop()
  const restart = poster || step === 7
  poster = false
  if (restart) show(0)
  play.classList.add('on')
  $('.play span').textContent = 'Pause'
  schedule()
}
range.oninput = () => {poster = false; show(+range.value); stop()}
const keys = document.querySelectorAll('.cap')
keys.forEach((button,i) => button.onclick = () => {
  keys.forEach((k,j) => k.setAttribute('aria-pressed',i===j))
  poster = true
  stop()
  $('.bar strong').textContent = ['Illustrative demo','Suggestions','All tools'][i]
  $('.player').hidden = i !== 0
  $('.caption').hidden = i === 0
  if (i === 0) return show(3)
  img.src = i === 1 ? 'assets/typing.png' : 'assets/tools.png'
  img.alt = i === 1 ? 'Hex+ with three suggestions above the keys' : 'Hex+ six-tile tools menu'
  $('.caption').textContent = i === 1 ? 'Tap a suggestion above the keys to complete a word.' : 'Open the grid to find emoji, text editing and more.'
  cue.textContent = 'Android emulator screenshot'
})
document.addEventListener('visibilitychange',() => {if(document.hidden && timer!==null)stop()})
