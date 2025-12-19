from kubernetes import client, config

# Load cluster config (works for Minikube)
try:
    config.load_kube_config()
    core_v1 = client.CoreV1Api()
    apps_v1 = client.AppsV1Api()
    print("✅ Kubernetes Client Connected")
except Exception as e:
    print(f"❌ Failed to load K8s config: {e}")

def get_pod_logs(pod_name, namespace):
    try:
        # Fetch logs
        logs = core_v1.read_namespaced_pod_log(name=pod_name, namespace=namespace)
        # Return last 20 lines (TinyLlama has a small brain, keep it short)
        return "\n".join(logs.splitlines()[-20:])
    except Exception as e:
        return f"Error getting logs: {e}"

def get_deployment_yaml(deployment_name, namespace):
    try:
        # Fetch the deployment object
        dep = apps_v1.read_namespaced_deployment(name=deployment_name, namespace=namespace)
        
        # We only care about the container resources (where the memory limit is)
        # We convert the object to a string so the AI can read it
        container_spec = dep.spec.template.spec.containers[0]
        return str(container_spec.resources)
    except Exception as e:
        return f"Error getting YAML: {e}"