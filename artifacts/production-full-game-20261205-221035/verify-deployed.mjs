import fs from 'node:fs';
const base='https://basketball-tracker-web.vercel.app';
const html=await(await fetch(base)).text();
const scripts=[...html.matchAll(/src="([^"]+\.js)"/g)].map(m=>m[1]);
const styles=[...html.matchAll(/href="([^"]+\.css)"/g)].map(m=>m[1]);
const checks={at:new Date().toISOString(),web:base,scripts,styles};
for(const path of scripts){const body=await(await fetch(new URL(path,base))).text();checks.largeClock=body.includes('live-clock-time'); checks.onCourt=body.includes('On court');checks.hostedApi=body.includes('https://basketball-tracker-api.onrender.com');}
for(const path of styles){const body=await(await fetch(new URL(path,base))).text();checks.breathingLiveIndicator=body.includes('live-breathe');}
const api='https://basketball-tracker-api.onrender.com';
checks.capabilities=await(await fetch(api+'/sync/capabilities')).json();
checks.existingLiveGames=await(await fetch(api+'/games/live')).json();
fs.writeFileSync(new URL('./deployed-checks.json',import.meta.url),JSON.stringify(checks,null,2));
console.log(JSON.stringify(checks,null,2));
if(!checks.largeClock||!checks.onCourt||!checks.hostedApi||!checks.breathingLiveIndicator)process.exitCode=1;

