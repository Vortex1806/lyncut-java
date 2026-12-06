# Local development. Needs: Docker, JDK 21, Maven, Node 22+.

.PHONY: start stop status logs wipe infra api worker web install

start:            ## start everything (Postgres, Redis, API, worker, frontend)
	./scripts/start.sh

stop:             ## stop everything, keep data
	./scripts/stop.sh

wipe:             ## stop everything and DELETE local database + Redis data
	./scripts/stop.sh --wipe

status:           ## what is running
	./scripts/status.sh

logs:             ## follow all app logs
	tail -n 30 -f .run/api.log .run/worker.log .run/web.log

# Single pieces, each in its own terminal tab:
infra:
	cd lyncut-java && docker compose up -d postgres redis

api:
	cd lyncut-java && mvn spring-boot:run

worker:
	cd lyncut-java && mvn spring-boot:run -Dspring-boot.run.profiles=worker

install:
	cd lyncut-web && npm install

web:
	cd lyncut-web && npm run dev -- -p 3100
