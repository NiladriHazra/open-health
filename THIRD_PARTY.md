# Third-party work in this repository

Open Health's own code and artwork are under the [Apache License 2.0](LICENSE). These parts belong to others and keep their own terms.

| Part | Where | Terms |
| --- | --- | --- |
| LiquidDroid, the glass controls | `vendor/liquiddroid` | Apache 2.0, with the notices in [`licenses`](vendor/liquiddroid/licenses) and [`THIRD_PARTY_NOTICES.md`](vendor/liquiddroid/compose-source/THIRD_PARTY_NOTICES.md) |
| Inter | `app/src/main/res/font` | [SIL Open Font License](licenses/OFL-Inter.txt) |
| Quicksand | `app/src/main/res/font` | [SIL Open Font License](licenses/OFL-Quicksand.txt) |
| Oswald | `app/src/main/res/font` | [SIL Open Font License](licenses/OFL-Oswald.txt) |
| Loading motion adapted from Loading UI | `Loading.kt` | [MIT](licenses/LoadingUI-MIT.txt) |
| Food facts | fetched when you search | [Open Food Facts](https://world.openfoodfacts.org/data), Open Database License |
| Forecasts | fetched when you turn weather on | [MET Norway](https://api.met.no/), CC BY 4.0 |

**Changed in this copy.** The bundled glass library normally carries some artwork that belongs to Apple. It's replaced here with blank pictures and an empty symbol list, so the library draws its Material icons instead. The exercise pictures, body figure, muscle map and age orb are also simpler than the ones in the released app.

**Not included.** The Samsung Health Data SDK and the Samsung Health Sensor SDK can't be shared, so you download them from Samsung. The README says where they go.

**Names and logos.** The logos under `drawable-nodpi/logo_*.png` belong to their companies. They appear only to show which service you're connecting, and the Apache License doesn't cover them. Open Health isn't made or endorsed by any of these companies.
