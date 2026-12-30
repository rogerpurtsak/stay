/**
 * Serialises vote submission: at most one request in flight, advance only once the server confirmed the vote,
 * and never send the same card twice. Pure logic so it can be unit-tested without React.
 */
export type SwipeSubmitterOptions = {
  post: (stayId: string, liked: boolean) => Promise<unknown>;
  onConfirmed: (stayId: string, liked: boolean) => void;
  onFailed: (error: unknown, stayId: string, liked: boolean) => void;
};

export type SwipeSubmitter = {
  /** Resolves true only if the vote was saved. Returns false (without calling the API) while another is saving. */
  submit: (stayId: string, liked: boolean) => Promise<boolean>;
  isSaving: () => boolean;
};

export function createSwipeSubmitter(opts: SwipeSubmitterOptions): SwipeSubmitter {
  let saving = false;
  const confirmed = new Set<string>();

  return {
    isSaving: () => saving,
    async submit(stayId, liked) {
      if (saving || confirmed.has(stayId)) return false;
      saving = true;
      try {
        await opts.post(stayId, liked);
        confirmed.add(stayId);
        opts.onConfirmed(stayId, liked);
        return true;
      } catch (e) {
        opts.onFailed(e, stayId, liked);
        return false;
      } finally {
        saving = false;
      }
    },
  };
}
