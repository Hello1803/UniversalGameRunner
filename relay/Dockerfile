FROM python:3.12-slim
WORKDIR /relay
COPY server.py /relay/server.py
RUN useradd --uid 10001 --create-home relay
USER relay
EXPOSE 8765/tcp
ENTRYPOINT ["python", "/relay/server.py", "--bind", "0.0.0.0", "--port", "8765"]
