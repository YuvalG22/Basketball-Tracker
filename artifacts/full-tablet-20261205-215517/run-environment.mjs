import fs from 'node:fs';
import express from 'file:///C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker API/Basketball-Tracker-API/node_modules/express/index.js';
import { createApp } from 'file:///C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker API/Basketball-Tracker-API/src/app.js';
import pool from 'file:///C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker API/Basketball-Tracker-API/src/db.js';
import { createServer } from 'file:///C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker Web/basketball-stats-web/node_modules/vite/dist/node/index.js';
const logPath = "C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker/artifacts/full-tablet-20261205-215517/api-observations.jsonl";
const app=express();
app.use(express.json());
app.use((req,res,next)=>{
  if(req.path.endsWith('/heartbeat') || req.path.startsWith('/events')) {
    const requestPath=req.path;
    res.on('finish',async()=>{
      const entry={at:new Date().toISOString(),path:requestPath,status:res.statusCode};
      if(requestPath.endsWith('/heartbeat')) {
        entry.heartbeat=req.body;
        const id=requestPath.split('/')[2];
        try { entry.game=(await pool.query('SELECT id,team_score,opponent_score,status,live_clock FROM games WHERE id=$1',[id])).rows[0]; } catch(e) {entry.error=e.message;}
      } else {
        const body=Array.isArray(req.body)?req.body:[req.body];
        entry.events=body.map(e=>({type:e.type,gameRemoteId:e.gameRemoteId,clock:e.clockSecRemaining}));
      }
      fs.appendFileSync(logPath,JSON.stringify(entry)+'\n');
    });
  }
  next();
});
app.use(createApp());
app.listen(3101,'127.0.0.1',()=>console.log('Updated API ready on http://127.0.0.1:3101'));
const vite=await createServer({
  root:"C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker Web/basketball-stats-web",configFile:"C:/Users/yuval/Desktop/Yuval/BasketballProject/Basketball-Tracker Web/basketball-stats-web/vite.config.js",
  plugins:[{name:'simulation-api',enforce:'pre',transform(code,id){
    if(id.replaceAll('\\','/').endsWith('/src/api/apiClient.js'))
      return code.replace('https://basketball-tracker-api.onrender.com','http://127.0.0.1:3101');
  }}],
  server:{host:'127.0.0.1',port:5177,strictPort:true}
});
await vite.listen(); console.log('Updated web ready on http://127.0.0.1:5177');

