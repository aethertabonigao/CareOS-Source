# Design system

The dashboard reference establishes a near-black canvas, narrow charcoal navigation rail, four compact KPI cards, paired chart panels and a queue table. CareOS uses that arrangement with its own geometric emblem, typography, measurements and staff-assigned priorities. Appointment activity, check-ins and department mix fill the chart surfaces using actual stored records. The attached image is a layout reference for the app and is excluded from distribution.

| Design token | Role |
|---|---|
| `#0B0B0D` | Dark canvas |
| `#111114` | Navigation rail |
| `#151518` and `#1B1B20` | Panels and elevated controls |
| `#2B2B32` | Hairline border |
| `#F4F4F5` and `#ACACB7` | Primary and secondary text |
| `#46D5A0` | Main action, selection and available status |
| Blue, amber and violet | Distinct data series and context accents |
| Segoe UI | Default body 13px, supporting labels 11px, section 16px, title 27px, KPI 29px |

Spacing follows a compact scale around 4, 8, 12, 16 and 24px. Rounded edges are 7px for controls and 14px for dashboard panels. Light colors use the same layout tokens. Reduced motion disables page fades. Consistent navigation, search, tables, dialogs, room panels and focus indicators share one stylesheet.

The emblem uses two connected brackets and a central node. Dedicated symbol, wordmark, horizontal, monochrome, dark and light PNGs plus the Windows ICO are in [docs/branding](docs/branding). It is used in the launcher, window icon, login, sidebar, startup view, profile/about dialog and public queue. Generated reports, print templates and an installer are planned.

| Component | Use |
|---|---|
| Workspace navigation | Collapsible categories, compact rail, active route, pins and recents |
| Top bar | Breadcrumb, hospital branch selector, command search, pin and employee menu |
| Workspace tabs | Open multiple permitted patient records beside the active module |
| KPI card | Value, metadata, seven-day sparkline, context tooltip and visit drill-down |
| Bar, line and donut plots | Selected date window, legends and appropriate record units |
| Operational queue | Staff priority and current status, selectable encounter |
| Hospital building | Tower cutaway with nine levels, a floor selector, status-colored room blocks and a bed inspector |
| Layout editor | Empty grid cells, drag-to-move blocks, explicit size and coordinate fields, and room and bed actions |
| Conversations | Icon launcher, separate conversation list and transcript, unread counts, and moderator review |
| Permission checklists | Filters, groups of actions with scope columns, and save and reset controls |
| Theme and motion | Employee-specific persistence in Supabase |

The sidebar groups work under Patient care, Hospital operations and Administration. Centered line icons and an icon-only compact mode reduce visual noise. The CareOS logo opens the dashboard, the collapse arrow stays in the header in both modes, and Settings sits in the footer. The top-right bell opens Notifications, and the account menu includes Sign out. Patient rows open a chart on click. Other operational tables keep the selected row's detail pane beside the list.

The hospital cutaway uses the room-block concept from the supplied reference and the CareOS color and type system. All rooms, furnishings, and labels are original schematic elements of the fictional hospital. Status is readable in text on each block and in the inspector. The edit dialog provides keyboard access to placement and size.

At 1366×768 the bottom dashboard row scrolls. The full layout is designed for larger desktops. Analytics are refreshed on load or range change and after returning to Overview. The public queue refreshes every 15 seconds. Live medical monitoring and predictive risk are outside the current dashboards.

