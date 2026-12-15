#!/usr/bin/env python3
"""Compare generated SCPDs with user-provided Samsung reference; no device access."""
from pathlib import Path
import xml.etree.ElementTree as ET
import json
ROOT=Path(__file__).resolve().parents[1]
BASE=ROOT/'build/samsung-reference'
NS={'s':'urn:schemas-upnp-org:service-1-0'}
def text(node,name):
 value=node.findtext('s:'+name,namespaces=NS)
 return value.strip() if value is not None else None
def model(path):
 root=ET.parse(path).getroot()
 states={}
 for node in root.findall('s:serviceStateTable/s:stateVariable',NS):
  name=text(node,'name')
  if name in states:raise ValueError('Duplicate state '+name)
  states[name]={'type':text(node,'dataType'),'events':node.get('sendEvents'),'default':text(node,'defaultValue')}
 actions={}
 for action in root.findall('s:actionList/s:action',NS):
  name=text(action,'name');args=[]
  if name in actions:raise ValueError('Duplicate action '+name)
  for arg in action.findall('s:argumentList/s:argument',NS):
   state=text(arg,'relatedStateVariable')
   if state not in states:raise ValueError(str(path)+': unresolved state '+str(state))
   direction=text(arg,'direction')
   if direction not in ('in','out'):raise ValueError('Invalid direction')
   args.append({'name':text(arg,'name'),'direction':direction,'type':states[state]['type']})
  actions[name]=args
 return {'actions':actions,'states':states}
def main():
 result={}
 for kind,ref in [('app','tmapplicationserver.xml'),('profile','tmclientprofile.xml')]:
  current=model(BASE/('current-'+kind+'-scpd.xml'));reference=model(BASE/ref)
  differences={name:{'current':current['actions'].get(name),'samsung':reference['actions'].get(name)} for name in sorted(set(current['actions'])|set(reference['actions'])) if current['actions'].get(name)!=reference['actions'].get(name)}
  state_diffs={name:{'current':current['states'].get(name),'samsung':reference['states'].get(name)} for name in sorted(set(current['states'])|set(reference['states'])) if current['states'].get(name)!=reference['states'].get(name)}
  result[kind]={'actionDifferences':differences,'stateDifferences':state_diffs,'current':current,'reference':reference}
  print(kind,'ACTION_DIFFERENCES',json.dumps(differences));print(kind,'STATE_DIFFERENCES',json.dumps(state_diffs))
 (BASE/'service-contract-audit.json').write_text(json.dumps(result,indent=2))
 print('SERVICE_CONTRACT_AUDIT_COMPLETE structural comparison only; not schema/trust/acceptance validation')
if __name__=='__main__':main()
