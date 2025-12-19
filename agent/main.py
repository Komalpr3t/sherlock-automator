from flask import Flask, request
from k8s_client import get_pod_logs, get_deployment_yaml
from llm_client import analyze_error
from git_client import create_pull_request
import json

app = Flask(__name__)

@app.route('/alert', methods=['POST'])
def handle_alert():
    data = request.json
    print("🚨 Alert Received from Prometheus!")
    
    # 1. Parse Alert Data
    try:
        alerts = data.get('alerts', [])
        if not alerts: return "No alerts", 200
        
        pod_name = alerts[0]['labels']['pod']
        namespace = alerts[0]['labels']['namespace']
        alert_name = alerts[0]['labels']['alertname']
        
        print(f"🔥 Issue detected: {alert_name} on {pod_name}")
        
        # 2. Gather Evidence
        logs = get_pod_logs(pod_name, namespace)
        # We assume the deployment name is 'broken-app' for this demo
        yaml_config = get_deployment_yaml("broken-app", namespace)
        
        # 3. Analyze with AI
        fix_suggestion = analyze_error(logs, yaml_config)
        print(f"💡 AI Suggestion:\n{fix_suggestion}")
        
        # 4. Fix it (Create PR)
        # Note: Replace 'YOUR_USERNAME/sherlock-demo-app' with your actual repo later
        # create_pull_request(
        #     repo_name="YOUR_GITHUB_USERNAME/sherlock-demo-app", 
        #     file_path="k8s/target-app/broken-deployment.yaml",
        #     new_content=fix_suggestion,
        #     pr_title=f"Fix {alert_name} for {pod_name}"
        # )
        
        return "Processed", 200

    except Exception as e:
        print(f"❌ Error processing alert: {e}")
        return "Error", 500

if __name__ == '__main__':
    app.run(host='0.0.0.0', port=5000)