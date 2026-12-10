import { useEffect } from "react";
import type { Slot } from "../types";

export type Light = "dawn" | "dusk";

/** Before 2pm local the app opens on the morning check-in; after, the evening one. */
export function slotForNow(now = new Date()): Slot {
  return now.getHours() < 14 ? "morning" : "evening";
}

export const lightFor = (slot: Slot): Light => (slot === "evening" ? "dusk" : "dawn");

export function useLight(light: Light) {
  useEffect(() => {
    document.documentElement.dataset.light = light;
  }, [light]);
}
