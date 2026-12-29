const fs = require('node:fs')
const vm = require('node:vm')
const assert = require('node:assert/strict')

// Run the embedded player script against a simulated article without opening a browser.
const source = fs.readFileSync('app/src/main/java/de/hoerraum/PublisherPlayer.kt', 'utf8')
const location = { origin: 'https://www.faz.net', pathname: '/podcasts/show/test.html' }
const script = source.split('private fun publisherState(')[1].split('"""')[1]
    .replace(/\$\{JSONObject.quote\(page\)\}/, JSON.stringify(location.origin + location.pathname))
    .replace('$command', '').replace('$seek', 'null').replace('$speed', '1.5')

function verify(audio, page = location) {
    const document = { readyState: 'complete', querySelector: s => s === 'audio' ? audio : null }
    return vm.runInNewContext(script, { location: page, document })
}
const sound = { paused: false, duration: 300, currentTime: 80, playbackRate: 1 }
assert.equal(verify(sound).rate, 1.5)
assert.equal(verify(null).adjusted, false)
assert.equal(verify(sound, { ...location, pathname: '/login' }), null)
assert.equal(verify({ paused: false, set playbackRate(value) { throw new Error('unsupported') } }).adjusted, false)
console.log('4 playback script scenarios passed')
