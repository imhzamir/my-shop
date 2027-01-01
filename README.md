# My Shop

Stock, purchases, sales, expenses and profit for one shop, in taka (৳).
Java 25, Spring Boot 4.2, Thymeleaf, Spring Data JPA and Liquibase. Data is kept in PostgreSQL. No internet is needed once it is built.

## Run

You need Java 25 and Docker, which runs the PostgreSQL database.

1. If there is no `.env` file yet, copy `.env.example` to `.env`. Fill in `DB_PASSWORD`, `SHOP_PASSWORD` and `SHOP_NAME`.
2. Start the database, then the app:

```bash
docker compose up -d --wait
./mvnw spring-boot:run
```

Open <http://localhost:8090> and log in as `admin` with your `SHOP_PASSWORD`. It is needed only on the first start,
which creates that admin; if it is empty, a random password is made and shown once in the log. After that, change it in the app.

To look around with four months of sample data (in memory, no database needed, separate from your own data):

```bash
SHOP_PASSWORD=demo ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
```

The demo also has a staff login: `staff` / `staff-demo`.

## Users

| | Admin | Staff |
|---|---|---|
| Make sales, print bills | yes | yes, dated today |
| Look up products and stock, print labels | yes | yes, without costs |
| Dashboard, reports, profit | yes | no |
| Count the cash | yes | yes, without seeing what should be there |
| Cash book, purchases, adjustments, expenses | yes | no |
| Add or edit products, cancel sales | yes | no |
| Manage users | yes | no |

Add people under **Users**. Changing a user's type, login or password logs them out at once.

After 5 wrong passwords, that computer has to wait 15 minutes before trying the same user again.

Staff cannot sell a bill for less than its usual prices minus 10% (`staff-max-discount-percent` in
`src/main/resources/application.yaml`). An admin can sell at any price.

Purchases, sales, adjustments, expenses and cancellations keep the user name of whoever entered or cancelled them.

Lost the admin password? Start once with `SHOP_RESET_PASSWORD=true SHOP_PASSWORD="new-password" ./mvnw spring-boot:run`, then start normally.

Settings go in `.env` or in environment variables, which win over `.env`.

| Variable | Default | |
|---|---|---|
| `SHOP_NAME` | My Shop | Shown on pages and bills |
| `SHOP_USER`, `SHOP_PASSWORD` | admin, random | First admin, used on the first start only |
| `SHOP_RESET_PASSWORD` | false | `true` gives that admin the password above |
| `SHOP_PORT` | 8090 | |
| `SHOP_ADDRESS` | | `127.0.0.1` lets only this computer connect. Empty = any computer on your network |
| `DB_PASSWORD` | | Database password |
| `DB_HOST`, `DB_PORT` | localhost, 5433 | For a PostgreSQL of your own |
| `DB_NAME`, `DB_USER` | myshop, myshop | For a PostgreSQL of your own |

The limits behind the dashboard suggestions (`restock-days`, `dead-stock-days`, `low-margin-percent`...) are in
`src/main/resources/application.yaml`.

## First steps

1. **Products > Categories**: add a category. Its code is made from the name: Batik 3 pc gets `BATIK3PC`.
2. **Products > Add product**: it gets a code made of its category, its supplier and the next number, such as
   `BATIK3PC-ISLA-001` for Islampur Fabrics. Codes never change; products from before suppliers were needed keep theirs.
3. **Purchases > New purchase**: enter what you buy. For goods already on the shelf, use the supplier "Opening stock".
4. **Labels**: print QR labels on A4 or on a 50 × 30 mm label printer.
5. **New sale**: scan the label with a USB or Bluetooth scanner (it types the code and presses Enter), or type a name.

## Category, type, brand and supplier

For American Eagle jeans from Islampur Fabrics, choose the category **Pant**, the type **Jeans** and the brand **American
Eagle**. With no item name, the type is the name: "Jeans, American Eagle, Blue, 32", code `PANT-ISLA-001`.

- **Type** is the kind within a category. It is not in the code, so it can be corrected later. Products can be searched
  and filtered by it, and **Reports** can group by it.
- **The supplier in a code is always right:** a product can only be bought from the supplier in its code. Add the same item
  from someone else as a product of its own. "Opening stock" and an empty supplier are still possible on a purchase.

## Sizes, colours and batches

- **A different item gets its own code.** Add product takes several sizes and colours at once (`M, L, XL` and
  `White, Navy` make six products). Type, brand and local/foreign can be set too; all of them are filters and report groups.
- **The same item bought again is a new batch.** Every purchase line makes the next batch of its product, such as
  `PANJ-001-02`, with its own date, supplier, cost and, if you like, its own sale price.
- **Every purchase entry has a unique code.** It is shown while you enter the purchase and is never used again.
- **Suppliers** keeps each wholesaler's contact details, purchases, prices over time and the profit from their goods. A new
  name typed on a purchase is added by itself; "Opening stock" is not a supplier.
- **Print labels per batch.** Scanning one sells from exactly that purchase. Selling by product code or name takes the
  oldest batch first. The cost is on the label only as a secret code, in letters and in the QR code (`PANJ-001-02 NPQBQD`).
  Scanning ignores it, so labels from before it was in the QR code work too.
- **Batches** lists what is still on the shelf, longest in the shop first. A product's page shows what each batch earned.
- Stock from before batches existed is batch 01, at its average cost.
- **Quantities are whole numbers everywhere.** To sell part of a kilo, use a smaller unit such as `g` and set the
  prices per that unit.

## Prices

- **Cost price** = buying price + fixed cost per item. **Sale price** = cost price + profit margin, rounded
  up to a whole taka. The usual profit (30%) and fixed cost are under **Price settings**. A product
  can have its own **fixed cost** and **profit margin** on its form, and both can be changed on a single purchase.
- Profit is counted from the cost price. What you pay the supplier does not include the fixed cost. Do not enter the same
  money again under Expenses.
- Labels print the cost price in letters: 0 to 9 are `Q M X R A K N T H Y`, and P, B, D and Z are fillers to skip.

## Customer dues

- On **New sale**, enter the cash received. If it is less than the bill, the rest stays due and a customer is needed.
  Leave cash empty when the bill is paid in full.
- **Customers and dues** lists who owes you and for how long. Open a customer to see their khata and receive a payment.
- For dues from your paper khata, add the customer and use **Add old due**. It is not counted as a sale.
- Staff can sell with a due and receive payments (always dated today). Only an admin can add old dues, edit customers
  or cancel a payment.
- The overview reminds you about dues older than `shop.late-due-days` (30). Payments clear the oldest due first.
- Profit counts a sale on the day it is made, even if part of it is still due.

## Online orders

For orders that come by Facebook, WhatsApp or phone. Store and online sales take their goods from the same stock.

- On **New sale**, choose **Online** and enter the customer, phone, address, delivery charge and any advance. The goods leave
  stock at once. Print the bill and put it on the parcel; it shows the address and the amount to collect.
- **Online orders** lists what is still open. Each order goes New > Packed > Sent > Delivered, and staff can move it. Only
  an admin can mark the **money received** or the **parcel returned**, both with the courier's cost.
- Money the courier still has to bring is shown there. It is never a customer's due, so it is not in their khata.
- A return puts the goods back in stock and takes the sale out of the reports, but the courier's cost stays as a loss.
- The overview reminds you about parcels sent more than `shop.late-parcel-days` (7) days ago.

## Cash book

It shows how much money should be in the drawer, in bKash, in Nagad and in the bank.

- **Cash book > Start**: enter what you have right now. From then on every form asks how something was paid, with Cash
  already chosen, and the cash book fills itself. What was entered before the start stays out of it.
- **New sale** takes two ways to pay on one bill ("Paid in two ways?"). Only what is really paid comes in, never a due.
- **Purchases** count as paid in full on their date. "Opening stock" and "Nothing was paid" take no money out.
- **Move money** is for cash you take home, put in, or bring to the bank. It is never an expense or a profit.
- **Count cash** every night. Staff type only what they counted; an admin sees what should be there and what is short or extra.
  The book then goes on from the counted money. Counting again on the same day corrects the first count.
- **A counted day never changes.** A later cancellation, or an entry with an older date, goes on the day it is made.
- An admin can also count bKash, Nagad or the bank, to match the real balance. Enter bKash charges under Expenses.
- Short or extra cash is not part of profit. The overview reminds you when a day ended without a count.

## How profit is worked out

- Goods must come in with a cost, through **New purchase** (write "Opening stock" for goods you already had). A stock
  adjustment only takes goods out, or puts back what an adjustment took out.
- If a batch has no cost, enter it on the product's page. The profit of its past sales is corrected.

- Each sale costs what **the batch it came from** cost, and keeps that cost. The average cost shown is of the goods still in stock.
- Gross profit = sales after discounts − cost of the goods sold.
- Net profit = gross profit − expenses − stock damaged or lost + delivery charges − courier costs.
- An online order counts on the day of the order. Its delivery charge and courier cost count once it is completed.
- Cancelled expenses stay in the list, but leave all reports.
- Cancelled sales leave all reports and their goods return to stock. A purchase can be cancelled until its goods move.
- Back-dated sales count on the date you give, but use the batches in stock at the time of entry.

## Development

The `dev` profile has its own database and web port, so it can run next to the live shop. It uses the PostgreSQL
installed on your computer (port 5432); the connection is in `src/main/resources/application-dev.yaml`. An empty
database gets four months of sample data on the first start.

```bash
./mvnw spring-boot:run -Pdev
```

In IntelliJ, run `MyShopApplication` with the active profile `dev` and the project folder as working directory.

Open <http://localhost:8091> and log in as `admin` / `12345` or `staff` / `staff-demo`.

- Templates, CSS and JavaScript: save and refresh the page.
- Java: recompile (your IDE's build, or `./mvnw compile` in a second terminal) and the app restarts by itself (with `-Pdev`).

| Profile | Start with | Address | Database |
|---|---|---|---|
| default (your shop) | `./mvnw spring-boot:run` | :8090 | PostgreSQL `myshop`, port 5433 |
| dev | `./mvnw spring-boot:run -Pdev` | :8091 | Your local PostgreSQL, port 5432 |
| demo | `-Dspring-boot.run.profiles=demo` | :8090 | In memory, lost on stop |

## Data and backup

All data is in PostgreSQL, in a Docker volume. **Never run `docker compose down -v`: it deletes everything.**

Back up while the shop is running, and keep a copy on another disk or computer:

```bash
docker compose exec -T db pg_dump -U myshop -Fc myshop > "myshop-$(date +%F).dump"
```

Restore, with the app stopped. This replaces the current data:

```bash
docker compose exec -T db pg_restore -U myshop -d myshop --clean --if-exists --single-transaction < myshop-2026-12-28.dump
```

## Database versioning

Liquibase creates and upgrades the schema at startup; Hibernate only validates it. Changesets are in
`src/main/resources/db/changelog/changes/` and run in file name order. To change the schema, add a new file such as
`019-supplier-phone.sql`. Never edit one that has already run, because Liquibase checks its checksum and refuses to start.

## Test

```bash
./mvnw test
```

The tests start their own temporary PostgreSQL in Docker and never use your database.
