import Image from "next/image";
import { isRemote } from "@/lib/imageUrl";
import { CategoryIcon } from "@/features/catalog/CategoryIcon";
import { TONE_CLASSES } from "@/lib/tones";
import type { LineThumbnail } from "@/lib/models/order";

/** Thumbnail drawn from the order snapshot (no live catalog needed): the stored image, or the placeholder pictogram. */
export function SnapshotArt({ thumbnail, sizes = "80px" }: { thumbnail: LineThumbnail; sizes?: string }) {
  if (thumbnail.url) {
    return (
      <div className="relative aspect-square w-full overflow-hidden bg-mist">
        <Image src={thumbnail.url} alt={thumbnail.alt} fill sizes={sizes} unoptimized={isRemote(thumbnail.url)} className="object-cover" />
      </div>
    );
  }
  const tone = TONE_CLASSES[thumbnail.tone];
  return (
    <div role="img" aria-label={thumbnail.alt} className={`grid aspect-square w-full place-items-center ${tone.bg} ${tone.fg}`}>
      <CategoryIcon icon={thumbnail.icon} className="size-[46%]" />
    </div>
  );
}
