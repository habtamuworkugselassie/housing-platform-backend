# From a site design to a bill of quantities and a work plan

Status: **step 1 built** (section 10), the rest is design. Written 2027-01-02 on
`feat/construction-tasks`; the open questions (section 11) still wait for the owner.

## 1. What this is for

A company attaches the design of a building (drawings or a model) to a construction project. From
it the platform proposes:

- a **bill of quantities (BoQ)**: every item of work with its quantity, unit, rate and cost, and
  under it the **orders**, the **cost breakdown**, the **material schedule**, the **budget** and
  later the **payment valuations**;
- a **work plan**: the phases, **tasks**, **milestones**, inspections and the order in which the work
  must happen.

Nothing the platform proposes is final. A person checks it, changes it and approves it. A wrong
quantity costs real money, so the platform never orders, budgets or schedules from a proposal that
nobody approved.

## 2. What already exists (reused, not rebuilt)

| Need | Already there |
|---|---|
| Keeping a design file | `ProjectDocument`: private files under `uploads/private/project-documents/`, read only through `/documents/{id}/file`, versions by name, types `PLAN` and `DRAWING`. Storage accepts PDF, images, DWG, DXF, DWF, IFC, RVT, SKP and PLN. |
| A bill of quantities | `BillOfQuantities` (`DRAFT`, `APPROVED`, `IN_USE`, `ARCHIVED`) with `BoQItem` lines: name, unit, quantity, unit price, total, and an optional marketplace listing and category. `/api/v1/bills-of-quantities`. |
| Ordering from the BoQ | `POST /api/v1/market/orders/from-boq` (`BoqOrderServiceImpl`) places marketplace orders per seller from BoQ lines. Each line shows how much was ordered and delivered. |
| Budget | `/construction-projects/{id}/budget`: planned (phase budgets) against spent (phases' actual costs) and committed (open material orders), revised by approved change orders. |
| Work | Phases (`ConstructionPhase`), tasks with one level of sub-tasks, milestones, issues, the site diary, change orders with a four-eyes rule, the schedule view. |
| Asking an AI service | The support chat's OpenAI-compatible settings (`app.support-chat.*`), used today for text only. |
| Background work | The translation drain shows how a job runs after the request and reports its state. |
| A separate service | The eTrade check calls its own container (`business-etrade-validation`). A design reader can live the same way. |

What is missing:
- reading a design;
- BoQ sections and item numbers;
- a cost breakdown per line;
- templates;
- linking BoQ lines to phases and tasks;
- task dependencies;
- the material schedule;
- valuations.

## 3. How a design becomes quantities (the honest part)

A building's quantities can only be read reliably from a **model that carries them**. Most
designs in Ethiopia are PDF or DWG drawings, where a computer sees lines, not walls. So there are
three ways in, and the design says which one it can use:

| Design file | How quantities are found | How good it is |
|---|---|---|
| **IFC model** (exported by Revit, ArchiCAD and other BIM tools) | Read the model's own quantities: each wall, slab, column, beam, door and window with its volume, area, length or count. | Good. The numbers come from the designer's model. Still checked by a person. |
| **Any design** (PDF, DWG, DXF, image) plus a few **figures the user types** | A **template** turns the figures (floor area per floor, number of floors, building type, structure type, number of rooms, wet rooms) into BoQ lines with formulas a quantity surveyor wrote. | An estimate, useful for budgeting and early ordering. Good enough as a first BoQ that the surveyor then corrects. |
| **PDF or image**, read by an AI model that can see pictures | The AI reads the plan's title block, dimensions and room schedule and **proposes the figures** for the template above. It never writes BoQ lines itself. | A help to fill the form, often wrong. Every figure is shown to the user to confirm. |

DWG is a closed format. The platform keeps DWG files but does not read them; the user exports
PDF, DXF or IFC from their CAD program. Reading DXF drawings (areas and lengths per layer) needs
layer naming rules that most offices do not follow, so it is left for later (section 10).

## 4. The flow

```mermaid
flowchart TD
  A[Attach design to the project<br/>Documents: PLAN, DRAWING or MODEL] --> B{What can be read?}
  B -->|IFC model| C[Read quantities from the model]
  B -->|PDF, DWG, image| D[User types the key figures<br/>AI may propose them from a PDF or image]
  D --> E[Apply the company's template]
  C --> F[Proposed BoQ lines<br/>each with its source]
  E --> F
  F --> G[Review: change, add, remove lines]
  G --> H[Draft BoQ]
  H --> I[Approved by someone else]
  I --> J[Plan the work: phases, tasks,<br/>milestones, inspections, order of work]
  I --> K[Cost breakdown, budget,<br/>material schedule]
  K --> L[Orders from BoQ lines<br/>with a needed-by date from the plan]
  J --> L
  M[New version of the design] --> N[Compare with the approved BoQ]
  N --> O[Proposed change order]
```

1. **Attach.** The user uploads the design on the project's Documents tab (type `PLAN`, `DRAWING`,
   or a new `MODEL` for IFC). Nothing new for storage.
2. **Take off.** On that document: **Create a BoQ from this design**. The platform picks the way in
   from the file (IFC: read the model; otherwise: the template form, with AI help if switched on)
   and runs the work in the background. The user sees "Reading the design…" and then the result.
3. **Review.** A table of proposed lines, grouped by section. Each line shows where it came from:
   - the model element;
   - the template rule and the figure it used;
   - or a line the user typed.

   The user edits quantities, removes lines and adds missing ones. Lines the template could not
   price are marked.
4. **Draft BoQ.** The reviewed lines become a `DRAFT` BoQ linked to the design document and its
   version.
5. **Approve.** Someone other than the person who made it approves it, as with change orders. An
   admin may. From then on the BoQ changes only through change orders.
6. **Plan the work.** From the approved BoQ the platform proposes phases, tasks, milestones,
   inspections and dependencies (section 7). The user reviews the proposal and creates it.
7. **Run the project.** The budget reads the approved BoQ. Orders are placed from BoQ lines. Tasks
   show the BoQ lines they deliver. Progress can be valued against the BoQ (section 6.5).
8. **Design changes.** A new version of the design starts a new takeoff. The platform compares it
   with the approved BoQ and proposes a **change order** with the differences, instead of changing
   an approved BoQ without a trace.

## 5. What goes under the BoQ

### 5.1 Structure

A BoQ has **sections** (trades), each with numbered items, the way quantity surveyors write them.

The list of sections is **data the owner edits**, not a list in code. The starting list is
the trade order Ethiopian BoQs usually follow. A quantity surveyor should correct it before it is
used:

1. Substructure (excavation, foundations, ground slab)
2. Concrete work (columns, beams, slabs, stairs)
3. Masonry / blockwork
4. Roofing
5. Carpentry and joinery (doors, windows, frames)
6. Metal work
7. Finishes (plastering, screeds, tiling, painting)
8. Sanitary and plumbing
9. Electrical installation
10. External works

Each line gets:

| Field | Why |
|---|---|
| Section and item number (`3.02`) | How a BoQ is read, referred to in contracts and in payment certificates. |
| Kind: measured, provisional sum, prime cost, daywork | Provisional and prime cost sums are amounts, not quantities. They are kept apart in totals. |
| Phase | So budget, tasks and progress follow the phases. |
| Source | The takeoff line, template rule or "typed", and the design version it came from. |
| Wastage % | Material ordered is more than material measured (cutting, breakage). |
| Rate breakdown | See 5.2. |

### 5.2 Cost breakdown (rate analysis)

A line's unit rate is built from parts, so the company sees where the money goes and can
compare with a contractor's price:

- **material**: each material per unit of work, with its quantity and price. For example, the
  cement, sand, aggregate and water in one m³ of concrete. A material can be linked to a
  marketplace listing for its current price, as BoQ lines already are;
- **labour**: hours per unit by trade, times the trade's hourly rate;
- **equipment**: hours or days per unit, times the rate;
- **subcontract**: a price per unit when the work is let out.

On top of the total: overhead %, profit % and contingency %, settings of the BoQ. **No VAT is added:**
the marketplace prices the lines are taken from already include VAT (`MarketListingService.normalisedPrice`),
so adding it again would count it twice.

The summary shows the cost by section, by phase and by part (material, labour, equipment,
subcontract).

The recipes (how much cement per m³, how many hours of a mason per m² of blockwork) are the
template's and a quantity surveyor writes them. **The platform ships no invented figures:** a
template line without a recipe stays unpriced until someone prices it.

### 5.3 Orders

Orders keep using the existing `from-boq` flow. Added:
- the quantity to order is the measured quantity plus wastage, less what is already ordered;
- a **needed-by date**: the start of the first task that uses the line, less the material's lead
  time. The procurement list shows what to order this week.

### 5.4 Material schedule

This adds up the materials of every line through the recipes. It gives the project's total cement,
steel, blocks, sand and so on, when each is needed (from the plan), how much is ordered, delivered
and used (from material usage), and what is left to order.

### 5.5 Budget

When a BoQ is approved, its totals per phase become the phases' planned budgets. The existing
`/budget` then compares planned (BoQ), spent, committed and revised (change orders) with no second
calculation.

### 5.6 Valuations (payment certificates)

This is later work. Each period, the quantity done per line times its rate gives the value of work
done, less retention and earlier certificates. It is prepared by one person and approved by another.

This is a record only. If the platform ever moves this money, it goes through the ledger
(`docs/LEDGER.md`), like every other payment.

### 5.7 Tender packages

This is later work. A section, or a set of lines, can be put out to tender to subcontractors. The
tender's documents get that part of the BoQ, and the awarded bid's rates fill the lines' subcontract
part.

## 6. What goes under the tasks

### 6.1 Generated from the approved BoQ

| Generated | From |
|---|---|
| **Phases** | The sections used, mapped to phase types by the template (Substructure to Foundation, Roofing to Roofing). A phase that already exists is reused. |
| **Tasks** | One task per section and phase, with sub-tasks for groups of lines ("Ground floor columns", "First floor slab"). The existing tasks keep one level of sub-tasks. Each task lists the BoQ lines it delivers. |
| **Estimated hours** | The labour part of the lines' rate breakdown times their quantities. |
| **Dependencies** | The template's order of work, finish-to-start with a lag in days: foundations before columns, structure before roof, first-fix services before plaster, plaster before paint. |
| **Dates** | From the project's start date, the dependencies and the estimated hours with the crew size the user gives. The user moves them. |
| **Milestones** | The end of each phase, plus the template's key events: foundations complete, structure complete, roof on, building watertight, services complete, practical completion, handover. |
| **Inspections (hold points)** | Checks that must pass before the next task starts, for example reinforcement inspected before a concrete pour, or drains tested before backfill. An inspection is a task of its own kind that blocks its successors until it is passed. |
| **Materials per task** | The BoQ lines' materials, so the site knows what must be on site before the task starts. |

### 6.2 Also under tasks (later)

- **Snag list** at handover: issues tied to a location and closed before the final milestone.
  The existing issues can carry this.
- **Labour per task** from the daily log: who worked, how many hours, against the estimate.
- **Critical path**: which tasks move the end date when they slip, from the dependencies.

## 7. Data model (proposal)

New migration **V136** on this branch (V135 is the highest). All tables belong to the company's
project and follow `ConstructionAccessGuard`.

| Table | Holds |
|---|---|
| `design_takeoffs` | Document and version, way in (`MODEL`, `TEMPLATE`, `AI_ASSISTED`), state (`QUEUED`, `RUNNING`, `READY`, `FAILED`), the typed figures (JSON), template used, error, who and when. |
| `takeoff_quantities` | One quantity read or computed: category (wall, slab, column…), description, unit, quantity, source reference (IFC element id or template rule), how sure (`MODEL`, `FORMULA`, `AI_PROPOSED`). |
| `boq_templates`, `boq_template_sections`, `boq_template_rules` | The company's or the platform's templates. A rule has a section, an item, a unit, a quantity formula over the typed figures or a takeoff category, a phase type, a recipe and its place in the order of work. An admin edits platform templates under `/api/v1/admin/boq-templates` (a controller in `admin.api`). A company copies one and edits its own. |
| `boq_items` (changed; built in V136) | Adds section (a name on the line; the sections' order is the order they first appear, so no table of its own), item number, kind, phase and wastage %. Later: source, takeoff quantity and design document version. |
| `boq_rate_components` (built in V136) | A line's cost parts: kind (material, labour, equipment, subcontract), description, quantity per unit, unit, rate, and an optional material or listing. |
| `bills_of_quantities` (changed; built in V136) | Adds overhead, profit and contingency percentages, who prepared it as it stands, who approved it and when. Later: the design document and version. |
| `project_task_boq_items` | Which BoQ lines a task delivers. |
| `project_task_dependencies` | Predecessor, successor, type (finish-to-start first) and lag in days. |
| `project_tasks` (changed) | Adds kind: work or inspection. |
| `project_milestones` (changed) | Adds kind: phase end, key event, inspection, payment, handover. |
| `boq_valuations`, `boq_valuation_lines` | Later (5.6). |

Statuses, kinds and units are served from `/choices` as today, so no screen lists them.

## 8. Endpoints (proposal)

Under `/api/v1/construction-projects/{id}`:

| Method and path | Does |
|---|---|
| `POST /documents/{docId}/takeoffs` | Starts a takeoff (202) with the way in and the typed figures. |
| `GET /takeoffs`, `GET /takeoffs/{tid}` | State and the proposed quantities and lines. |
| `POST /takeoffs/{tid}/boq` | Creates the draft BoQ from the reviewed lines. |
| `POST /bills-of-quantities/{boqId}/approve` | Approval by someone other than its maker. |
| `GET /bills-of-quantities/{boqId}/cost-breakdown` | Totals by section, phase and part, with overhead, profit, contingency and VAT. |
| `GET /bills-of-quantities/{boqId}/materials` | The material schedule. |
| `POST /bills-of-quantities/{boqId}/plan/preview` | The proposed phases, tasks, milestones, inspections and dependencies, not saved. |
| `POST /bills-of-quantities/{boqId}/plan` | Creates what the user kept from the preview. |
| `GET /procurement` | What to order and by when. |
| `POST /takeoffs/{tid}/compare` | Differences between a new design version and the approved BoQ, as a proposed change order. |

The existing `/api/v1/bills-of-quantities` and `from-boq` stay as they are.

## 9. Screens

- **Website** (the whole flow):
  - on a document, "Create a BoQ from this design";
  - the figures form;
  - the review table (the shared `DataTable`, a `RowActionForm` to edit a line);
  - the BoQ by section with the cost breakdown;
  - the plan preview;
  - the material schedule and procurement list;
  - the admin's template editor.
- **App**:
  - attach a design (`file_picker` already takes PDF);
  - see the BoQ by section and its cost breakdown;
  - approve a BoQ;
  - see the tasks' BoQ lines and materials.

  Long reviews stay on the website.
- **Amharic**: every new sentence, marked for native review, as usual.

## 10. Order of delivery

| Step | Gives | Needs |
|---|---|---|
| 1 (**built**) | BoQ sections, item numbers, kinds, phase link, rate breakdown, cost summary; BoQ approval by a second person; the approved BoQ sets the phases' budgets. Website editor and summary; app read and approve. | Nothing new. |
| 2 | Templates (admin and company) and the figures form: a first BoQ from any design. | A first template from a quantity surveyor (open question 2). |
| 3 | Plan the work from the BoQ: phases, tasks, estimated hours, milestones, inspections, dependencies; the schedule view draws the dependencies. | Step 1. |
| 4 | Material schedule, needed-by dates, procurement list; ordering adds wastage. | Steps 1 to 3. |
| 5 | IFC takeoff through a small separate service (IfcOpenShell, whose licence is LGPL-3.0; to be confirmed) running beside the application like the eTrade service. | Open question 1. |
| 6 | New design version compared with the approved BoQ, proposed as a change order. | Step 5 for models; step 2 for figures. |
| 7 | AI help to read a PDF or image plan into the figures form. | Open question 4. |
| 8 | Valuations, tender packages, snag list, critical path. | Open question 5. |

Steps 1 to 4 work for every project whatever its design files are, so they come first.

## 11. Open questions for the owner

1. **Which design files do your customers have?** If almost nobody has an IFC model, step 5
   waits and the template route carries the feature.
2. **Who writes the first template?** The quantities per m², the recipes and the labour hours must
   come from a quantity surveyor or a partner firm. The platform will not invent them. Should
   prices come from the marketplace listings, from the company, or both?
3. **Approval:** must a BoQ always be approved by a second person, as change orders are? Or may a
   small company approve its own?
4. **Sending designs to an AI service.** Designs are a company's private documents. Reading them
   with an outside AI service sends them to that service. Is that allowed, with which provider,
   and must the company switch it on itself? Until you decide, step 7 is not built.
5. **Valuations:** are payment certificates wanted? Will money for them ever move through the
   platform (then the ledger applies)?
6. **DWG:** is asking users to export PDF, DXF or IFC acceptable, or must DWG be read, which needs
   a licensed converter?
7. **Units and standard:** which method of measurement should the BoQ follow, and which units are
   allowed (m, m², m³, kg, ton, pcs, ls)?

## 12. Risks

| Risk | How the design handles it |
|---|---|
| Wrong quantities cost money | Everything generated is a proposal. Each line shows its source. Approval by a second person. Nothing is ordered or budgeted from a draft. |
| Invented rates look official | No figure ships in code. Unpriced lines are marked and cannot be approved as priced. |
| An approved BoQ changes silently | After approval only change orders change it. A new design version produces a proposed change order. |
| Private designs leave the platform | AI reading is off until the owner decides (question 4), and then per company. |
| Large model files | Read in the background with a size limit (50 MB, as documents). A failure is shown with its reason, and the template route is offered instead. |
| Tests pass on H2 but the schema differs in Postgres | The V136 migration is run against a Postgres built from the migrations before it is called done. |
