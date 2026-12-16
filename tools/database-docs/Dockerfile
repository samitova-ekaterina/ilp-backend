# The Graphviz, Pango and DejaVu fonts of Ubuntu 24.04 drew the saved drawings: a box is as wide as its text in them.
FROM ubuntu:24.04
RUN apt-get update \
    && DEBIAN_FRONTEND=noninteractive apt-get install --yes --no-install-recommends \
        python3 python3-psycopg2 graphviz fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/*
COPY database_docs.py /app/database_docs.py
