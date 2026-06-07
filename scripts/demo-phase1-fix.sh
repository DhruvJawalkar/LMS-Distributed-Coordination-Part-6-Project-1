#!/bin/bash
echo "Resetting inventory for 978-0-13-468599-1 to 1 copy..."
curl -s -X POST http://localhost:8083/catalog/978-0-13-468599-1/reset

echo ""
echo "Firing 2 concurrent SAFE checkout requests (Redis lock)..."
curl -s -X POST http://localhost:8081/loans/checkout \
  -H "Content-Type: application/json" \
  -d '{"memberId":"M001","isbn":"978-0-13-468599-1"}' &
curl -s -X POST http://localhost:8082/loans/checkout \
  -H "Content-Type: application/json" \
  -d '{"memberId":"M002","isbn":"978-0-13-468599-1"}' &
wait

echo ""
echo "Checking final inventory (expect 0 — exactly one checkout succeeded):"
curl -s http://localhost:8083/catalog/978-0-13-468599-1/availability
echo ""
echo "Checking loans (expect exactly 1 loan):"
curl -s http://localhost:8081/loans
echo ""
