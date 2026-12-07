#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
printf '%s  %s\n' '621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8' 'gradle/wrapper/gradle-wrapper.jar' | shasum -a 256 -c -
