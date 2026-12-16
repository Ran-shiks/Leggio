import { When as BaseWhen, type World } from './world';

const acted = new WeakSet<World>();

/** True once a When step ran: after that, shared Given/Then steps only check and never set things up. */
export const hasActed = (world: World): boolean => acted.has(world);

type Fn = (ctx: { world: World }, ...args: never[]) => unknown;

/** `When` that marks the scenario as acted (playwright-bdd needs the wrapper to look like the step function). */
export const When = ((pattern: string, fn: Fn) => {
  const wrapper = async ({ world }: { world: World }, ...args: never[]) => {
    acted.add(world);
    return fn({ world }, ...args);
  };
  Object.defineProperty(wrapper, 'length', { value: fn.length });
  (BaseWhen as unknown as (p: string, f: Fn) => void)(pattern, wrapper);
}) as unknown as typeof BaseWhen;
