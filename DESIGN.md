# Ace's look: Liquid Glass, adapted for Android

The owner's spec (version 3.4.0). No Apple fonts, SF Symbols or logos.

- Content first. Floating surfaces (top bar, search, mini player, tab bar, menus, sheets) are frosted glass.
- Colours: glass is white 55-70% (light) or #1C1C1E 55-65% (dark), with a 1dp white rim 40-60% that fades. Accent #0A84FF, red #FF453A, green #30D158. Text 90/60/35%.
- Type: Inter (falls back to Roboto): 34 Bold, 22 SemiBold, 17 SemiBold, 15 Regular, 11 Medium; tabular numbers. Material Symbols Rounded icons.
- Components: glass capsule top bar 48dp and search 44dp; mini player card r24 with 48dp art r10, thin progress, shuffle, previous, play, next, repeat; floating tab bar capsule r28, 64dp, 16dp margins, selected = accent on a glass pill; capsule buttons (pressed: darker, scale 0.97); sliding segmented control; frosted switches; see-through sliders; menus and sheets r20, rows 44dp, hairlines 10%; thumbnails r16, 8dp gaps.
- Layout: 4dp grid, 16dp padding, edge to edge, concentric corners, 48dp touch targets.
- Depth: blur, fill, rim and a soft shadow (y 8, blur 24, 12%); at most 2 glass layers; a scrim behind text on busy art.
- Speed: blur on Android 12+ only, 85% fill below; blur only bars that show; light and dark; a side rail on tablets.

## Where Ace differs, on purpose
- Small text keeps 4.5:1 contrast (3.2.0 promised it): light theme accent is #0066CC, red #C4281F, green text #137A3A, and faint text is stronger than 35%.
- Screens keep their large titles instead of a top bar capsule.
