# Airbyte Local Kubernetes Environment

Run a production-like Airbyte environment locally using:

* k3d (lightweight Kubernetes)
* Helm (Airbyte deployment)

## Requirements

MacOS with Homebrew.

Install required tools:

./prepare.sh

## Quick Start

Start everything:

make start

Check pods:

make status

Open Airbyte UI:

make port-forward

Then open:

http://localhost:8000

## Step-by-step Setup

Create cluster:

make create-cluster

Create namespace:

make create-namespace

Install Airbyte:

make install

Check status:

make status

Open UI:

make port-forward

## Logs

Server logs:

make logs-server

Worker logs:

make logs-worker

## Upgrade Airbyte

make upgrade

## Remove Airbyte

make uninstall

## Destroy cluster

make delete-cluster
