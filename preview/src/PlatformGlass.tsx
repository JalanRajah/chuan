import type { GlassLayerProps } from './lib/glass-layer'
import { TabBarGlass } from './lib/glass-tab-bar'

// Settings supplies its own ink and the results have their own frost. Sampling
// the icons as search grows would otherwise dim the entire field, including the input.
export function PlatformGlass({ live = false, ...props }: Pick<GlassLayerProps, 'disabled' | 'droplet' | 'restHeight' | 'live'>) {
  // Only the receiving dock may bend a lifted icon. Swap just the canvas on exit
  // so a late SVG decode or a cached frame can never paint into the resting glass.
  return <TabBarGlass key={live ? 'receiving' : 'rest'} {...props} surface="clear" backdrop=".settings-sheet"
    live={live} except={live ? undefined : '.lifted-shortcut'} look={{ adaptive: false }}
    tint={0} blur={0} pull={false} />
}
