#!/usr/bin/env bash
# Plain wait (lets a node job that lost its host wind down). usage: sleep-for.sh <seconds>
t0=$(date +%s); until [ $(( $(date +%s) - t0 )) -ge "$1" ]; do sleep 5; done
