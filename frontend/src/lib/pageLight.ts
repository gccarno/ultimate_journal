import { lightFor, slotForNow, useLight } from "./light";

/** Pages other than Today take their light from the clock. */
export const usePageLight = () => useLight(lightFor(slotForNow()));
