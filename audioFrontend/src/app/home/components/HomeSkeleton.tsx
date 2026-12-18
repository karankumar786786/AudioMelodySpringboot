/** Home skeleton: artist card, gaano ki shelf, shorts. */
import { Skeleton } from "@/components/ui/skeleton";
import { SHELF_CARD_WIDTH } from "./SongShelf";

const CARDS = [1, 2, 3, 4, 5, 6];

/** HomeSkeleton component (kaam upar file header me). */
export function HomeSkeleton() {
  return (
    <div className="px-4 sm:px-6 md:px-8 xl:px-10 pb-20 bg-background select-none">
      <div className="space-y-7 pt-4">
        <Skeleton className="h-56 sm:h-64 rounded-2xl" />
        <div className="space-y-3">
          <Skeleton className="h-7 w-36 rounded-lg" />
          <div className="flex gap-3 overflow-hidden">
            {CARDS.map((i) => (
              <div key={i} className={`space-y-2.5 ${SHELF_CARD_WIDTH}`}>
                <Skeleton className="aspect-square rounded-xl" />
                <Skeleton className="h-3.5 w-4/5" />
                <Skeleton className="h-2.5 w-1/2" />
              </div>
            ))}
          </div>
        </div>
        <div className="space-y-3">
          <Skeleton className="h-7 w-36 rounded-lg" />
          <div className="flex gap-3 overflow-hidden">
            {CARDS.map((i) => (
              <Skeleton
                key={i}
                className={`aspect-[3/5] rounded-xl ${SHELF_CARD_WIDTH}`}
              />
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
