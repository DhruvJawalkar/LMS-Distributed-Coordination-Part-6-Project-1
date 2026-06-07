up:
	docker compose up --build -d

down:
	docker compose down -v

bootstrap:
	@echo "Seeding catalog..."
	@sleep 5
	@bash scripts/bootstrap.sh

demo:
	@echo "=== Phase 1 Demo: Double Checkout Bug ==="
	@bash scripts/demo-phase1-bug.sh
	@echo ""
	@echo "=== Phase 1 Demo: Redis Lock Fix ==="
	@bash scripts/demo-phase1-fix.sh

logs:
	docker compose logs -f loan-svc-1 loan-svc-2 catalog-svc
