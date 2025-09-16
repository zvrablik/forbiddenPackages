 # Check dulicated classes 
 
* better view match two jar files and list all conflicts of two jars together
* check only jar files used, do not check same jars with different versions
* check war files too

# check references

* check not only imports but if class is used with full package name
* check usages in projects, after compilation analyze classes - same way as classes in dependencies jar files?

# check packages



# all 

forbiddenPrefixes with alternative built in flag javaEE to automatically set forbiddenPRefixes of all JavaEE8 package 
prefixed which are renamed to jakarta prefixes.
**  get list of packages from openrewrite or the javaee8 documentation, remember some javax prefixes are \
not renamed to jakarta and some packages are outside and/or not renamed e.g. javax.mail now jakarta.mail, but implementation \
package names have not changed using com.sun.*

