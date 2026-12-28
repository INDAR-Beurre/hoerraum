const fs = require("node:fs"), vm = require("node:vm"), assert = require("node:assert/strict")
const page = 'https://www.faz.net/podcasts/test/episode-123.html'
const src = fs.readFileSync("app/src/main/java/de/hoerraum/Subscription.kt", "utf8").split('"""')[1].replace(/\$\{JSONObject.quote\(page\)\}/,JSON.stringify(page))
function check({url=page,loading=false,wall=false,logged=false,login=false,body=false,rights=false,podcast=true}) {
  const values = {
    '[data-selector="media-label"] button[track-label="Podcast"]': podcast,
    '#faz-paywall, .wall.paywall': wall ? {querySelector:s=>s.includes("paywall-login-button") && login}:null,
    '.wall--is-logged-in': logged,
    '.walled-content [data-selector="body-elements-container"]': body,
    '[data-selector="article-rights"]':rights
  }
  return vm.runInNewContext(src,{location:new URL(url),document:{readyState:loading?'loading':'complete',querySelector:s=>values[s]}})
}
assert.equal(check({body:true,rights:true}),1)
assert.equal(check({wall:true,login:true,logged:true}),2)
assert.equal(check({wall:true,login:true}),3)
for(const fixture of [{},{wall:true},{body:true},{body:true,rights:true,wall:true},{body:true,rights:true,loading:true},{body:true,rights:true,podcast:false},{body:true,rights:true,url:'https://id.faz.net/login'}])assert.equal(check(fixture),0)
console.log("10 access detection scenarios passed")
