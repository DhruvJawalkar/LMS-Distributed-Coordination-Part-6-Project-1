#!/bin/bash
set -e
BASE_URL="http://localhost:8083"
echo "Resetting book inventory..."
for isbn in "978-0-13-468599-1" "978-0-13-235088-4" "978-0-20-163361-0"; do
    curl -s -X POST "$BASE_URL/catalog/$isbn/reset"
    echo "Reset $isbn to 1 copy"
done
echo "Bootstrap complete."
