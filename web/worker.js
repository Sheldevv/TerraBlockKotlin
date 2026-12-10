/**
 * TerraBlock web build: the game is pure static files (TeaVM JS + assets), so the
 * Worker just serves them.
 */
export default {
  async fetch(request, env) {
    return env.ASSETS.fetch(request);
  },
};
