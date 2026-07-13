{ pkgs ? import <nixpkgs> {} }:

let
  pythonEnv = pkgs.python3.withPackages (ps: with ps; [
    pip
    setuptools
    wheel
  ]);
in
pkgs.mkShell {
  buildInputs = [
    # Java 25 toolchain — sets JAVA_HOME; use ./gradlew for builds (wrapper pins Gradle version)
    pkgs.jdk25
    pkgs.gradle

    pkgs.adr-tools
    pkgs.kubernetes-helm
    pkgs.nodejs_22
    pythonEnv
  ];

  shellHook = ''
    # Create a local venv for adr-viewer if it doesn't exist
    if [ ! -d .nix-venv ]; then
      echo "Creating virtual environment for adr-viewer..."
      python -m venv .nix-venv
      .nix-venv/bin/pip install --quiet adr-viewer
    fi

    # Activate the venv
    source .nix-venv/bin/activate

    # Command to view ADRs
    view-adrs() {
      adr-viewer --adr-path $(cat .adr-dir) --serve --port 8000
    }
    export -f view-adrs

    # Local npm global prefix so `npm install -g` works without sudo
    export NPM_CONFIG_PREFIX="$PWD/.nix-npm"
    export PATH="$NPM_CONFIG_PREFIX/bin:$PATH"

    # Install openspec on first entry
    if ! command -v openspec >/dev/null 2>&1; then
      echo "Installing @fission-ai/openspec..."
      npm install -g @fission-ai/openspec@latest
    fi
  '';
}
