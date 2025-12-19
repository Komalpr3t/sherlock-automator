import requests
from kubernetes import client, config

# 1. Find the crashing pod
config.load_kube_config()
v1 = client.CoreV1Api()
pods = v1.list_namespaced_pod("default", label_selector="app=broken-app")

if not pods.items:
    print("❌ Could not find the broken-app pod!")
    exit(1)

pod_name = pods.items[0].metadata.name
print(f"🎯 Found victim pod: {pod_name}")

# 2. Send the fake alert to Sherlock
alert_payload = {
    "alerts": [
        {
            "labels": {
                "alertname": "PodCrashed",
                "pod": pod_name,
                "namespace": "default"
            }
        }
    ]
}

print("🚀 Sending alert to Sherlock...")
try:
    response = requests.post("http://localhost:5000/alert", json=alert_payload)
    print(f"✅ Status Code: {response.status_code}")
    print(f"Response: {response.text}")
except Exception as e:
    print(f"❌ Failed to connect to Sherlock: {e}")