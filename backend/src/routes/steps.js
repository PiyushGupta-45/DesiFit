import { Router } from 'express';
import mongoose from 'mongoose';
import { authenticate } from '../middleware/auth.js';
import { validSteps, summarize } from '../utils/steps.js';

const schema = new mongoose.Schema({
  userId: { type: mongoose.Schema.Types.ObjectId, required: true },
  day: { type: String, required: true },
  counters: { type: Map, of: Number },
});
schema.index({ userId: 1, day: 1 }, { unique: true });
const DailySteps = mongoose.model('DailySteps', schema);
const router = Router();
router.use(authenticate);

router.route('/:device').get(sync).put(sync);

async function sync(req, res, next) {
  try {
    const { device } = req.params;
    const userId = req.auth.sub;
    if (!/^[a-f0-9]{32}$/.test(device)) return res.sendStatus(400);
    const filter = { userId };
    if (req.method === 'PUT') {
      const days = req.body;
      if (!validSteps(days)) return res.sendStatus(400);
      // A retry, or an older request arriving late, cannot add the same steps twice.
      await DailySteps.bulkWrite(Object.entries(days).map(([day, count]) => ({
        updateOne: {
          filter: { userId, day },
          update: { $max: { [`counters.${device}`]: count } },
          upsert: true,
        },
      })));
      filter.day = { $in: Object.keys(days) };
    }
    const rows = await DailySteps.find(filter).lean();
    return res.json({ days: summarize(rows, device) });
  } catch (error) {
    return next(error);
  }
}

export default router;
