from github import Github
import os

# You will set this in your terminal later: export GITHUB_TOKEN=...
GITHUB_TOKEN = os.getenv("GITHUB_TOKEN")

def create_pull_request(repo_name, file_path, new_content, pr_title):
    if not GITHUB_TOKEN:
        print("⚠️ No GITHUB_TOKEN found. Skipping PR creation.")
        return

    try:
        g = Github(GITHUB_TOKEN)
        repo = g.get_repo(repo_name)
        
        # 1. Get the main branch
        source_branch = repo.get_branch("main")
        
        # 2. Create a new branch name (e.g., fix-crash-randomnumber)
        import random
        new_branch_name = f"sherlock-fix-{random.randint(1000, 9999)}"
        
        repo.create_git_ref(ref=f"refs/heads/{new_branch_name}", sha=source_branch.commit.sha)
        
        # 3. Update the file in the new branch
        # (For this demo, we assume we are updating 'broken-deployment.yaml')
        contents = repo.get_contents(file_path, ref=new_branch_name)
        repo.update_file(contents.path, "Sherlock Fix: Increase Memory", new_content, contents.sha, branch=new_branch_name)
        
        # 4. Open the PR
        pr = repo.create_pull(
            title=pr_title,
            body="Sherlock (AI) detected a crash and generated this fix.",
            head=new_branch_name,
            base="main"
        )
        
        print(f"✅ Pull Request Created: {pr.html_url}")
        return pr.html_url

    except Exception as e:
        print(f"❌ Git Error: {e}")