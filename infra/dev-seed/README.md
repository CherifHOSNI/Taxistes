# Demo data (development only)

`seed.sh` fills the local database of `infra/docker-compose.yml` with 100 000 reports around 27 Tunisian cities
(Grand Tunis, Sfax, Sousse, Kairouan, Bizerte, Gabès, Djerba…), on about 5 000 taxis:

- 85 % of the reports name a taxi; each taxi has a hidden "quality" that sets its share of positive reports,
  so the ranking on the home page has clear best and worst taxis;
- about 30 % positive reports (good driving, fair fare…), the rest spread over the problem types;
- 15 % exact pins, 70 % on the 100 m grid, 15 % area only, placed in the gazetteer like the API does;
- dates over the last 12 months, 96 % published and 4 % pending, from 25 000 pretend devices.

```sh
docker compose -f infra/docker-compose.yml up -d db
(cd backend && ./mvnw spring-boot:run)   # once, so Flyway applies every migration
infra/dev-seed/seed.sh                   # ~5 min; N=20000 for another volume
infra/dev-seed/seed.sh --clean           # remove the demo data
```

On a Mac with Colima, export `DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"` first.

Seeded reports carry `details = {"seed": true}` and seeded taxis are listed in the table `dev_seed_taxi`, so
`--clean` removes exactly what the script added. The script only talks to the local compose container: **never
run it against a shared or production database.**
