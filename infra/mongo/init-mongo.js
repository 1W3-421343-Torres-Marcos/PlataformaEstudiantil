const aiDbName = process.env.AI_MONGO_DB || "ai_transcripts";
const aiUser = process.env.AI_MONGO_USER;
const aiPass = process.env.AI_MONGO_PASSWORD;

const engDbName = process.env.ENGAGEMENT_MONGO_DB || "engagement_chat";
const engUser = process.env.ENGAGEMENT_MONGO_USER;
const engPass = process.env.ENGAGEMENT_MONGO_PASSWORD;

if (!aiUser || !aiPass || !engUser || !engPass) {
  throw new Error("Faltan variables de entorno MongoDB para inicializar usuarios aislados.");
}

const aiDb = db.getSiblingDB(aiDbName);
aiDb.createUser({
  user: aiUser,
  pwd: aiPass,
  roles: [{ role: "readWrite", db: aiDbName }]
});
aiDb.createCollection("transcripts");

const engDb = db.getSiblingDB(engDbName);
engDb.createUser({
  user: engUser,
  pwd: engPass,
  roles: [{ role: "readWrite", db: engDbName }]
});
engDb.createCollection("chat_social");
engDb.createCollection("chat_academic");
