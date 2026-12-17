/**
 * Inngest function "lake-hourly": har ghante ke 5ve minute pe coreEngine ko bolo ki lake bucket ki nayi
 * activity files Postgres ke totals (streams, analytics, user_taste) me jod de.
 *
 * Kaam coreEngine karta hai (POST /webhook/lake/aggregate); yahan sirf ghadi hai. Dobara chalana safe hai:
 * coreEngine watermark rakhta hai, to fail + retry kuch do baar nahi ginta.
 */
import { inngest } from "../inngest";
import { lakeApi } from "../axios";

/** Ek run me itni baar tak (backlog ho to coreEngine "more": true lautata hai). */
const MAX_ROUNDS = 6;

type AggregateResult = {
    ran: boolean;
    files: number;
    newEvents: number;
    plays: number;
    skips: number;
    users: number;
    more: boolean;
};

export const lakeHourly = inngest.createFunction(
    {
        id: "lake-hourly",
        // Ek waqt pe ek hi run - coreEngine bhi advisory lock rakhta hai, ye bas faltu calls bachata hai
        concurrency: { limit: 1 },
        retries: 3,
        triggers: [{ cron: "TZ=UTC 5 * * * *" }],
    },
    async ({ step }) => {
        const rounds: AggregateResult[] = [];
        for (let i = 0; i < MAX_ROUNDS; i++) {
            const result = await step.run(`aggregate-${i}`, async () => {
                const res = await lakeApi.post<AggregateResult>("/aggregate");
                return res.data;
            });
            rounds.push(result);
            if (!result.more) break;
        }
        return {
            rounds: rounds.length,
            newEvents: rounds.reduce((sum, r) => sum + r.newEvents, 0),
            more: rounds[rounds.length - 1]?.more ?? false,
        };
    },
);
