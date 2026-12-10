"""Verify submitted Maven manifest paths using the workflow's scoped token."""
import json
import os
import urllib.request

owner, name = os.environ['GITHUB_REPOSITORY'].split('/')
query = '''query($owner:String!,$name:String!,$after:String){repository(owner:$owner,name:$name){dependencyGraphManifests(first:100,after:$after){nodes{filename parseable}pageInfo{hasNextPage endCursor}}}}'''
paths = []
cursor = None
while True:
    request = urllib.request.Request('https://api.github.com/graphql',
        data=json.dumps({'query':query,'variables':{'owner':owner,'name':name,'after':cursor}}).encode(),
        headers={'Authorization':'Bearer '+os.environ['GITHUB_TOKEN'],'Content-Type':'application/json'})
    with urllib.request.urlopen(request, timeout=30) as response:
        data = json.load(response)
    if data.get('errors'):
        raise RuntimeError('Dependency graph metadata unavailable; do not infer repair')
    page = data['data']['repository']['dependencyGraphManifests']
    paths.extend(node['filename'] for node in page['nodes'])
    if not page['pageInfo']['hasNextPage']:
        break
    cursor = page['pageInfo']['endCursor']
print(json.dumps({'manifest_paths':paths}, sort_keys=True))
if 'pom.xml' not in paths or any(p.startswith('/') or p.startswith('file:') for p in paths):
    raise SystemExit('Missing repository-relative pom.xml or stale absolute manifest remains')
