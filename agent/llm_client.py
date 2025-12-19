import requests
import json

# Configuration
OLLAMA_URL = "http://localhost:11434/api/generate"
MODEL_NAME = "tinyllama"  # Change to 'llama3.2' if using that

def analyze_error(logs, current_yaml):
    print(f"🤖 Consulting {MODEL_NAME}...")
    
    prompt = f"""
    You are a Kubernetes Expert.
    
    Situation:
    A pod crashed. 
    Logs: {logs}
    Current Config: {current_yaml}
    
    Task:
    The memory limit is too low. Fix it.
    
    Output:
    Return ONLY a valid YAML snippet for resources with increased memory.
    """

    try:
        response = requests.post(OLLAMA_URL, json={
            "model": MODEL_NAME,
            "prompt": prompt,
            "stream": False
        })
        
        result = response.json().get('response', '')
        return result.strip()
    except Exception as e:
        print(f"❌ AI Error: {e}")
        return None