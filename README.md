# Sleigh List

Holiday gift exchanges: shared wish lists, hidden claims, budgets, a Secret Santa
draw and an AI gift finder, over a 100,000-product Amazon catalog.
Spring Boot + JDBC + MySQL. CSCI 4370 term project.

## Run it

```bash
docker run -d --name sleighlist-mysql -e MYSQL_ROOT_PASSWORD=mysqlpass -p 33306:3306 mysql:8.4
docker cp data/amazon_categories_cleaned.csv sleighlist-mysql:/var/lib/mysql-files/
docker cp data/amazon_products_cleaned.csv sleighlist-mysql:/var/lib/mysql-files/
docker exec -i sleighlist-mysql mysql -uroot -pmysqlpass < ddl.sql
docker exec -i sleighlist-mysql mysql -uroot -pmysqlpass < data.sql
mvn clean package && java -jar target/sleighlist-1.0-SNAPSHOT.jar
```

Open http://localhost:8081 and log in as `olivia.chen` / `password`.

For the AI gift finder, copy `.env.example` to `.env` and set `GEMINI_API_KEY`.
Without a key it falls back to a built-in keyword parser.

See `readme.txt` for the full setup, test accounts and team contributions.
