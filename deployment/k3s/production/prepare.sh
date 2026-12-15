#!/usr/bin/env bash

set -e

echo "-------------------------------------"
echo "Airbyte Local Environment Preparation"
echo "-------------------------------------"

check_command() {
    if command -v $1 &> /dev/null
    then
        echo "$1 already installed"
    else
        echo "Installing $1..."
        brew install $1
    fi
}

echo "Checking Homebrew..."
if ! command -v brew &> /dev/null
then
    echo "Homebrew not found. Install from https://brew.sh"
    exit 1
fi

echo "Checking Docker..."
if ! docker info > /dev/null 2>&1
then
    echo "Docker is not running. Please start Docker Desktop."
    exit 1
fi

check_command kubectl
check_command helm
check_command k3d
check_command k9s

echo "Updating helm repositories..."
helm repo add airbyte https://airbytehq.github.io/helm-charts || true
helm repo update

echo "-------------------------------------"
echo "Environment ready"
echo "-------------------------------------"

kubectl version --client
helm version
k3d version

echo "Done."