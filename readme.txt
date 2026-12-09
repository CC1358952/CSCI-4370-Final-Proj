Sleigh List
CSCI 4370 Term Project

Group name: Sleigh List (ugrad - 3)

Team members and contributions

Aiden Mori-Lair
  - Frontend design: every page layout, the CSS design system and client-side JavaScript.
  - Connected the frontend to the backend: Mustache templates, the page controllers and
    services for groups, lists, claims, budget, Secret Santa and the AI gift finder.
  - Gift finder AI integration (Google Gemini reads your answers and curates the top picks).
  - Video: Cover the entire frontend and functionality, perf.txt / indexing, and associated files and how they work with the frontend.

Joshua Lumogdang
  - Backend Setup: Set up the Spring Boot/Maven project (pom.xml) and core backend structure.
  - Database Connection: Configured the MySQL/JDBC DataSource in application.properties.
  - Authentication & Security: Implemented signup, login, logout, and BCrypt password hashing.
  - Route Protection: Built AuthInterceptor and WebConfig to restrict unauthenticated access.
  - security.txt report
  - Video: Recorded project intro, build/startup steps, login/registration flow, and security walkthrough.
  - AI Usage: Utilized AI tools (Gemini) for project planning, organization, and troubleshooting.

Caleb Cort
  - SQL Queries: Wrote and tested the SQL queries needed for features in queries.sql including the necessary complex queries with JOINS and aggregates
  - Query Rules: Created rules within queries to enforce the desired behaviors
  - Testing: Verified each query with multiple test cases from the actual dataset
  - Video: Covered SQL queries, products page, claims feature, and list. Spliced and edited the final video

Landon Plumlee
  - Project Brainstorming: Developing initial project outline and concept.
  - Finding Dataset: Finding a relevant dataset on Kaggle to be used.
  - Database Design: Design and normalize the database structure
  - prelim and db_design reports
  - Enforce Project Coherence and Consistency: Ensure proposed design changes don't break
    other parts of the design, and remain possible.
  - Video: Go over prelim, db_design, and ddl.sql files.

Jase
  - Data Preprocessing: Converted the Kaggle dataset into usable format for Windows and Mac/Linux MySQL.
  - Database Insertion: Imported the cleaned Kaggle dataset and inserted realistic sample data into database.
  - Data Source: Created datasource.txt and instructions for setting up the local database.
  - Video: Discussed Kaggle data, preprocessing, and database setup instructions.

What it does
  Sleigh List runs holiday gift exchanges. Members join a group with an invite code,
  share wish lists built from a 100,000-product Amazon catalog, and claim gifts from each
  other's lists ("I'm buying this") without the list owner ever seeing who claimed what.
  Each user tracks spending against a budget, groups run a Secret Santa draw that respects
  exclusions, and an AI gift finder turns a plain-English description into a catalog search.

Pages (all content comes from the database)
  /groups                 Your groups, create a group, join with a code
  /groups/{id}            Group dashboard: members, list stats, top categories
  /lists                  My wish lists: create, share, edit priorities and notes
  /lists/{id}/view        A member's list with claims (and "Preview as" the owner)
  /products               Browse and filter 100k products, add to a list
  /finder                 AI gift finder
  /budget                 Claimed gifts per recipient against your budget
  /groups/{id}/santa      Secret Santa exclusions, draw and private reveal
  /login.html, /register.html


Technologies
  - Java 17 (built and tested with JDK 21)
  - Spring Boot 3.4.4: spring-boot-starter-web, spring-boot-starter-jdbc,
    spring-boot-starter-mustache (Mustache templates), spring-boot-starter-test
  - Spring Security Crypto (BCryptPasswordEncoder), included in the Project 2 starter code
  - Jackson (JSON for the Gemini API), bundled with spring-boot-starter-web
  - MySQL 8.4 in Docker, MySQL Connector/J, plain JDBC with PreparedStatement
  - Maven
  - Google Gemini API (Interactions API, gemini-3.1-flash-lite with backup models, called with Java's built-in java.net.http.HttpClient)
  - HTML, CSS and vanilla JavaScript; Plus Jakarta Sans from Google Fonts
  - Python and pandas (data/Data Preprocessing.ipynb) to prepare the product CSV
  No third-party libraries beyond Spring Boot and the Project 2 starter dependencies.


Database connection (JDBC)
  Database name: csx370_sleigh_list
  Username:      root
  Password:      mysqlpass
  URL:           jdbc:mysql://localhost:33306/csx370_sleigh_list
  (set in src/main/resources/application.properties; DB_URL, DB_USERNAME and DB_PASSWORD
  environment variables override them)


Test accounts (from data.sql)
  olivia.chen   / password
  ethan.brooks  / password
  maya.patel    / password

How to set up and run
  1. Start MySQL 8.4 in Docker (the class instance on port 33306 works too):
       docker run -d --name sleighlist-mysql -e MYSQL_ROOT_PASSWORD=mysqlpass \
         -p 33306:3306 mysql:8.4

  2. Copy the product CSVs to the folder MySQL can load files from:
       docker cp data/amazon_categories_cleaned.csv sleighlist-mysql:/var/lib/mysql-files/
       docker cp data/amazon_products_cleaned.csv sleighlist-mysql:/var/lib/mysql-files/

  3. Create the schema, then load the data:
       docker exec -i sleighlist-mysql mysql -uroot -pmysqlpass < ddl.sql
       docker exec -i sleighlist-mysql mysql -uroot -pmysqlpass < data.sql

  4. Enable Gemini for the gift finder (required for /finder).
       cp .env.example .env     then set GEMINI_API_KEY in .env
     The gift finder needs a Gemini key; without one it shows an error.

  5. Build and run (from the project root):
       mvn clean package
       java -jar target/sleighlist-1.0-SNAPSHOT.jar
     or: mvn spring-boot:run

  6. Open http://localhost:8081 and log in with a test account.


Files
  prelim.pdf                  Initial project report
  db_design.pdf               ER model, relations, functional dependencies, normalization
  ddl.sql                     Schema, constraints and indexes
  data.sql                    Demo data (loads the CSVs, then INSERTs)
  queries.sql                 Every query the app runs, with purpose and URL
  perf.txt                    Indexes with before/after timings
  security.txt                Password storage
  datasource.txt              Where the data came from
  data/                       Product CSVs and the preprocessing notebook
  src/                        Spring Boot application


AI use disclosure  
    - the frontend helped with Mustache templates, CSS and JavaScript and teaching for frontend
    - the Gemini gift finder integration and is also part of the project
    - used it for connecting the backend to the frontend
    - caleb used Claude as a project management tool and validated writen SQL queries were correct. all queries were fully written by caleb

